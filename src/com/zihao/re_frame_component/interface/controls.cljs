(ns com.zihao.re-frame-component.interface.controls
  "Unstyled native controls. Callers own labels, classes and domain actions."
  (:require [com.zihao.re-frame-component.ui.ime-safe.interface :as ime]))

(defn button
  "Actions never submit a surrounding form unless explicitly marked :type \"submit\"."
  [attrs & children]
  (into [:button (merge {:type "button"} attrs)] children))

(defn text-location-binding
  "Invoke on-location for a modified click or F12 on a text selection. Measure
  from the matching element, across syntax spans, in zero-based UTF-16 units."
  [selector on-location]
  (let [visit (fn [event node offset]
                (when-let [el (some-> node .-parentElement (.closest selector))]
                  (when (.contains (.-currentTarget event) el)
                    (let [range (.createRange js/document)]
                      (.setStart range el 0)
                      (.setEnd range node offset)
                      (.preventDefault event)
                      (on-location el (count (.toString range)) (.-altKey event))))))]
    {:on-click (fn [event]
                 (when (or (.-metaKey event) (.-ctrlKey event))
                   (let [x (.-clientX event) y (.-clientY event)]
                     (if (.-caretPositionFromPoint js/document)
                       (when-let [p (.caretPositionFromPoint js/document x y)]
                         (visit event (.-offsetNode p) (.-offset p)))
                       (when-let [p (.caretRangeFromPoint js/document x y)]
                         (visit event (.-startContainer p) (.-startOffset p)))))))
     :on-key-down (fn [event]
                    (when (= "F12" (.-key event))
                      (let [selection (.getSelection js/window)]
                        (when (pos? (.-rangeCount selection))
                          (let [r (.getRangeAt selection 0)]
                            (visit event (.-startContainer r) (.-startOffset r)))))))}))

(defn link
  "Ordinary links and downloads. Use navbar-nav-link for route selection."
  [{:keys [target rel] :as attrs} & children]
  (into [:a (cond-> attrs (and (= target "_blank") (nil? rel)) (assoc :rel "noopener"))] children))

(defn form
  "Run native constraint validation first. Hand the submitter a single FormData
  snapshot, never a traced event or a map that loses repeated field names."
  [{:keys [on-data] :as attrs} & children]
  (into [:form (-> (merge {:method "post" :auto-complete "off"} attrs)
                   (dissoc :on-data)
                   (assoc :on-submit (fn [event]
                                       (.preventDefault event)
                                       (when on-data
                                         (on-data (js/FormData. (.-currentTarget event)))))))]
        children))

(defn input
  "Browser-owned by default, including passwords, checkboxes and numbers.
  Text with an :on-value callback uses the IME-safe editing contract."
  [attrs]
  (if (:on-value attrs) (ime/input attrs) [:input attrs]))

(defn textarea [attrs]
  (if (:on-value attrs) (ime/textarea attrs) [:textarea attrs]))

(defn field-group
  "Disable a group of controls together while a request is in progress."
  [{:keys [busy?] :as attrs} & children]
  (into [:fieldset (assoc (dissoc attrs :busy?) :disabled (boolean busy?) :aria-busy (boolean busy?))]
        children))

(defn allow-discard?
  "Synchronous guard for both in-page actions and route transitions."
  [dirty? message]
  (or (not dirty?) (js/confirm message)))

(defn audio-preview [{:keys [src label]}]
  [:audio {:controls true :src src :aria-label label :preload "metadata"}])

(defn notice
  "Announce status politely unless the message requires immediate attention."
  [{:keys [urgent? tag] :or {tag :div} :as attrs} & children]
  (into [tag (assoc (dissoc attrs :urgent? :tag) :role (if urgent? "alert" "status"))] children))

(defn file-picker
  "Pass a stable vector of Files and allow the same file to be chosen again."
  [{:keys [on-files] :as attrs}]
  [:input (assoc (dissoc attrs :on-files) :type "file"
                 :on-change (fn [event]
                              (let [input (.-currentTarget event)
                                    files (vec (array-seq (.-files input)))]
                                (set! (.-value input) "")
                                (when (seq files) (on-files files)))))])

(defn native-select
  "Native picker for FormData, required placeholders and empty-string choices.
  :default-value seeds a draft; :value with :on-select controls the selection."
  [{:keys [items on-select] :as attrs}]
  (into [:select (cond-> (dissoc attrs :items :on-select)
                   on-select (assoc :on-change #(on-select (.. % -currentTarget -value))))]
        (map (fn [{:keys [value label disabled?]}]
               [:option {:key value :value value :disabled disabled?} label]))
        items))

(defn data-table
  "A read-only table with column headers. Supply keyed Hiccup rows as children."
  [headers rows]
  [:table
   [:thead (into [:tr] (map (fn [label] [:th {:scope "col"} label])) headers)]
   [:tbody rows]])
