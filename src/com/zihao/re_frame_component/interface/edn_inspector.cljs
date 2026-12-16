(ns com.zihao.re-frame-component.interface.edn-inspector
  (:require [com.zihao.re-frame-component.ui.disclosure.interface :as disclosure]
            [com.zihao.re-frame-component.ui.edn-inspector.model :as model]
            [reagent.core :as r]))

(defn- button [label disabled? action]
  [:button {:type "button" :disabled (boolean disabled?) :on-click (fn [_] (action))} label])

(defn- copy-value [text]
  (r/with-let [status (r/atom nil)]
    (button (or @status "复制") false
            #(if-let [clipboard (.-clipboard js/navigator)]
               (-> (.writeText clipboard text)
                   (.then (fn [] (reset! status "已复制")))
                   (.catch (fn [_] (reset! status "复制失败"))))
               (reset! status "无法复制")))))

(declare tree-node)

(defn- children [{:keys [schema locked] :as ctx} node path spec protected?]
  (into [:div.edi-children]
        (for [[k value] (model/rows node)
              :let [child-spec (if (= :map (:kind node)) (get schema k)
                                   (when (:many spec) (assoc spec :many false)))]]
          ^{:key k}
          [tree-node ctx value (conj path k) child-spec
           (or protected? (and (empty? path) (contains? locked k)))])))

(defn- tree-node [{:keys [on-nav busy? edit! locked] :as ctx} node path spec protected?]
  (r/with-let [open? (r/atom (empty? path))]
    (let [{:keys [kind items text tag]} node
          label (or (peek path) "EDN")
          id (when (and on-nav (= "ref" (:type spec)) (not (:many spec)))
               (model/ref-id node))
          heading [:<> [:code.edi-key (str label)]
                   [:small (or tag (name kind))
                    (when items (str " · " (if (= kind :map) (quot (count items) 2) (count items))))
                    (when spec (str " / " (:type spec) (when (:many spec) " 多值")))
                    (when protected? " · 只读")]]
          actions [:span.edi-actions
                   (when id (button (str "查看 #" id) busy? #(on-nav id)))
                   ^{:key text} [copy-value text]
                   (when-not (or protected? (and (empty? path) (seq locked)))
                     (button "编辑" busy? #(edit! node label)))]]
      [:div.edi-node {:data-kind (name kind)}
       (if items
         [disclosure/disclosure
          {:open? @open? :on-open-change #(do (reset! open? %) true)
           :attrs {:class "edi-group"}
           :trigger-children [(disclosure/chevron {:class "edi-chevron"}) heading]
           :body-children [actions]
           :panel-children (when @open? [[children ctx node path spec protected?]])}]
         [:div.edi-row heading [:code.edi-value text] actions])])))

(defn- preview [diff]
  (into [:div.edi-diff]
        (if (seq diff)
          (for [{:keys [key before after removed added]} diff]
            ^{:key (or key "root")}
            [:div [:code.edi-key (or key "EDN")]
             (when before [:div.edi-minus "− " [:code before]])
             (when after [:div.edi-plus "+ " [:code after]])
             (when (seq removed) [:div "撤回：" (interpose "、" removed)])
             (when (seq added) [:div "新增：" (interpose "、" added)])])
          [[:p "字段值未变化，请在源码中检查格式或顺序。"]])))

(defn- editor [label value busy? change!]
  [:textarea {:aria-label label :spell-check false :disabled busy? :value value
              :rows (min 24 (max 5 (+ 2 (count (re-seq #"\n" value)) (quot (count value) 70))))
              :on-change #(change! (.. % -target -value))}])

(defn inspector
  "Mount with a key for the entity + confirmed revision. :edn seeds one draft;
  :on-save receives its exact source and never clears it. The host validates,
  persists, guards navigation and remounts on success. :on-dirty reports edges.
  :schema maps printed keys to {:type string :many boolean}; :on-nav receives
  safe numeric ref IDs. :read-only-keys protects top-level attributes.
  Load /re-frame-component/edn-inspector.css and serve the shared UI SDK."
  [{:keys [edn schema on-nav on-save on-dirty busy? read-only-keys]}]
  (r/with-let [original edn
               baseline (model/parse original)
               draft (r/atom original)
               mode (r/atom :tree)
               focus (r/atom nil)]
    (let [source @draft
          dirty? (not= source original)
          locked (set (map str read-only-keys))
          {:keys [root error]} (if dirty? (model/parse source) baseline)
          diff (when root (model/changes (:root baseline) root schema))
          forbidden (some (comp locked :key) diff)
          problem (or error (when forbidden (str forbidden " 为只读字段，请恢复原值。")))
          change! (fn [s]
                    (let [was-dirty? (not= @draft original)]
                      (reset! draft s)
                      (when (and on-dirty (not= was-dirty? (not= s original)))
                        (on-dirty (not= s original)))))
          switch! (fn [m] (reset! focus nil) (reset! mode m))
          ctx {:schema schema :locked locked :busy? busy? :on-nav on-nav
               :edit! (fn [node label] (reset! focus {:node node :label label :base source}))}]
      [:section.edn-inspector {:aria-label "EDN 检查器" :aria-busy (boolean busy?)}
       [:div.edi-toolbar
        (for [[m label] [[:tree "树形"] [:source "源码"] [:diff "预览变更"]]]
          ^{:key m} [:button {:type "button" :aria-pressed (= m @mode)
                              :disabled (and (= m :diff) (or (not dirty?) (some? error)))
                              :on-click #(switch! m)} label])
        [:small {:role "status"} (cond busy? "保存中…" dirty? "未保存" :else "")]
        (button "取消" (or busy? (not dirty?)) #(do (change! original) (switch! :tree)))
        (when on-save
          [:button.edi-save {:type "button" :disabled (boolean (or busy? problem (not dirty?)))
                             :on-click #(if (= @mode :diff) (on-save @draft) (switch! :diff))}
           (if (= @mode :diff) "确认保存" "保存…")])]
       (when problem [:p.edi-error {:role "alert"} problem])
       (cond
         @focus
         (let [{:keys [node label base]} @focus
               value (subs source (:start node) (- (count source) (- (count base) (:end node))))]
           [:div [:p "编辑 " [:code.edi-key (str label)] " 的 EDN 值"]
            (editor (str label) value busy? #(change! (model/splice base node %)))
            (button "完成" (or busy? error) #(reset! focus nil))
            (button "放弃本次编辑" busy? #(do (change! base) (reset! focus nil)))])
         (or error (= :source @mode))
         (editor "EDN 源码" source busy? #(do (switch! :source) (change! %)))
         (= :diff @mode) (preview diff)
         :else [tree-node ctx root [] nil false])])))
