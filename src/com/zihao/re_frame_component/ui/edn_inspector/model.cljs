(ns com.zihao.re-frame-component.ui.edn-inspector.model
  "A source index, not an EDN evaluator. Keep even numeric literals and tagged
  data as text. The host's EDN reader and schema remain authoritative."
  (:require [clojure.string :as str]))

(def ^:private token-pattern
  ;; Include trivia in the scan for exact offsets. The last alternative catches
  ;; incomplete strings and other unmatched characters instead of skipping them.
  #"[\s,]+|;[^\r\n]*|#\{|[\[\](){}]|\"(?:[^\"\\]|\\[\s\S])*\"|\\(?:[A-Za-z0-9]+|[\s\S])|[^\s,;\[\](){}\"\\]+|[\s\S]")

(defn- tokens [source]
  (loop [parts (re-seq token-pattern source) pos 0 result []]
    (if-let [s (first parts)]
      (let [end (+ pos (count s))]
        (recur (next parts) end
               (if (re-find #"^[\s,;]" s) result
                   (conj result {:start pos :end end :text s}))))
      result)))

(def ^:private collections
  {"{" [:map "}"] "#{" [:set "}"] "[" [:vector "]"] "(" [:list ")"]})

(defn- fail [token message]
  (throw (ex-info message {:pos (:start token)})))

(defn- scalar-kind [{s :text :as token}]
  (cond
    (= s "nil") :nil
    (#{"true" "false"} s) :boolean
    (str/starts-with? s "\"")
    (if (re-matches #"\"(?:[^\"\\]|\\(?:[\\\"bfnrt]|u[0-9a-fA-F]{4}))*\"" s)
      :string (fail token "字符串未闭合或转义无效"))
    (str/starts-with? s "\\")
    (if (re-matches #"\\(?:[\s\S]|newline|space|tab|return|backspace|formfeed|u[0-9a-fA-F]{4}|o[0-7]{1,3})" s)
      :char (fail token "字符无效"))
    (#{"##NaN" "##Inf" "##-Inf"} s) :number
    (re-find #"^[+-]?\d" s)
    (if (re-matches #"[+-]?(?:\d+N|\d+/\d+|\d+(?:\.\d*)?(?:[eE][+-]?\d+)?M?|0[xX][\da-fA-F]+N?)" s)
      :number (fail token "数字格式无效"))
    (or (re-find #"^[#'@`~^]|^::|:$" s) (re-find #"[@`~^]" s))
    (fail token "仅支持 EDN 数据")
    (str/starts-with? s ":") :keyword
    :else :symbol))

(declare read-node)

(defn- read-group [source ts i depth kind close]
  (let [open (ts i)]
    (loop [j (inc i) items [] seen #{}]
      (let [token (get ts j)]
        (cond
          (nil? token) (fail open (str "缺少 " close))
          (= close (:text token))
          (do
            (when (and (= :map kind) (odd? (count items)))
              (fail (peek items) "缺少对应的值"))
            [(assoc open :kind kind :items items :end (:end token)
                    :text (subs source (:start open) (:end token))) (inc j)])
          :else
          (let [[node k] (read-node source ts j (inc depth))
                unique? (or (= kind :set) (and (= kind :map) (even? (count items))))]
            (when (and unique? (seen (:text node)))
              (fail node "重复的键或集合元素"))
            (recur k (conj items node) (if unique? (conj seen (:text node)) seen))))))))

(defn- read-node [source ts i depth]
  (let [{s :text :as token} (ts i)]
    (when (> depth 128) (fail token "嵌套层级过深"))
    (if-let [[kind close] (collections s)]
      (read-group source ts i depth kind close)
      (cond
        (#{"}" "]" ")"} s) (fail token (str "多余的 " s))
        (re-matches #"#[A-Za-z][\w.*/+!?-]*" s)
        (do
          (when-not (get ts (inc i)) (fail token "标签后缺少值"))
          (let [[value j] (read-node source ts (inc i) (inc depth))]
            [(assoc token :kind :tag :tag s :end (:end value)
                    :text (subs source (:start token) (:end value))) j]))
        :else [(assoc token :kind (scalar-kind token)) (inc i)]))))

(defn parse [source]
  (try
    (let [ts (tokens source)]
      (when (empty? ts) (fail nil "请输入一个 EDN 值"))
      (let [[node j] (read-node source ts 0 0)]
        (when-let [extra (get ts j)] (fail extra "只能输入一个 EDN 值"))
        {:root node}))
    (catch :default e
      (let [prefix (subs source 0 (or (:pos (ex-data e)) 0))]
        {:error (str "第 " (inc (count (re-seq #"\n" prefix))) " 行，第 "
                     (- (count prefix) (.lastIndexOf prefix "\n")) " 列：" (ex-message e))}))))

(defn splice [source {:keys [start end]} replacement]
  (str (subs source 0 start) replacement (subs source end)))

(defn rows [{:keys [kind items]}]
  (if (= kind :map)
    (map (fn [[k v]] [(:text k) v]) (partition 2 items))
    (map-indexed vector items)))

(defn- fields [root]
  (if (= :map (:kind root)) (into {} (rows root)) {nil root}))

(defn changes [before after schema]
  (let [old (fields before) new (fields after)]
    (for [k (distinct (concat (keys old) (keys new)))
          :let [a (get old k) b (get new k)]
          :when (not= (:text a) (:text b))]
      (let [many? (and (:many (get schema k))
                       (every? #(or (nil? %) (#{:vector :list :set} (:kind %))) [a b]))
            left (when many? (map :text (:items a)))
            right (when many? (map :text (:items b)))]
        {:key k :before (:text a) :after (:text b)
         :removed (remove (set right) left) :added (remove (set left) right)}))))

(defn ref-id [node]
  (let [s (if (= :map (:kind node)) (get-in (fields node) [":db/id" :text]) (:text node))]
    (when (and s (re-matches #"[1-9]\d*" s) (js/Number.isSafeInteger (js/Number s)))
      (js/Number s))))
