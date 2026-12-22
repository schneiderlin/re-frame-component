(ns com.zihao.re-frame-component.ui.submenu
  (:require [com.zihao.re-frame-component.interface.controls :as c]
            [com.zihao.re-frame-component.ui.anchor.interface :as anchor]
            [reagent.core :as r]))

(defn submenu [{:keys [label trigger-attrs panel-attrs item-attrs items disabled?]}]
  (r/with-let [open? (r/atom false)
               trigger (atom nil)
               panel (atom nil)
               stop (atom nil)
               timer (atom nil)
               cancel! #(js/clearTimeout @timer)
               dismiss! (fn [reason]
                          (cancel!)
                          (reset! open? false)
                          (when (= reason "escape-key") (some-> @trigger .focus)))
               bind! (fn [node]
                       (when-let [cleanup @stop] (cleanup) (reset! stop nil))
                       (reset! panel node)
                       (when node
                         (let [layer (anchor/bind-layer! node {:topLayer true :onDismiss dismiss!
                                                              :contains #(some-> @trigger (.contains %))})
                               place (anchor/position! @trigger node {:side "right" :align "start"
                                                                      :sideOffset 0 :collisionPadding 6})]
                           (reset! stop (fn [] ((:stop place)) ((:stop layer)))))
                         nil))
               enter! (fn []
                        (cancel!)
                        (reset! open? true)
                        (r/after-render #(some-> @panel (.querySelector "button") .focus)))]
    [:div {:on-pointer-enter #(when (and (= "mouse" (.-pointerType %)) (not disabled?))
                               (cancel!) (reset! open? true))
           :on-pointer-leave #(when (= "mouse" (.-pointerType %))
                               (reset! timer (js/setTimeout (fn [] (dismiss! nil)) 180)))}
     [c/button (assoc trigger-attrs :ref #(do (reset! trigger %) nil)
                      :disabled disabled? :aria-expanded @open? :aria-haspopup "menu"
                      :style {:display "flex" :align-items "center" :justify-content "space-between"}
                      :on-click enter!
                      :on-key-down #(when (= "ArrowRight" (.-key %)) (.preventDefault %) (enter!)))
      label [:svg {:width 14 :height 14 :viewBox "0 0 12 12" :aria-hidden true}
             [:path {:d "M4 2l4 4-4 4" :fill "none" :stroke "currentColor" :stroke-width 1.5}]]]
     (when (and @open? (not disabled?))
       [:div (assoc panel-attrs :ref bind! :role "menu" :aria-label label
                    :style {:position "fixed" :inset "auto" :margin 0 :display "grid" :gap "2px"
                            :width "max-content" :max-width "calc(100vw - 12px)" :z-index 1500}
                    :on-key-down (fn [e]
                                   (let [target (.-target e)]
                                     (case (.-key e)
                                       "ArrowLeft" (do (.preventDefault e) (dismiss! "escape-key"))
                                       "ArrowDown" (do (.preventDefault e) (.focus (or (.-nextElementSibling target) (.-firstElementChild @panel))))
                                       "ArrowUp" (do (.preventDefault e) (.focus (or (.-previousElementSibling target) (.-lastElementChild @panel))))
                                       nil))))
        (for [{:keys [id label on-select]} items]
          ^{:key id} [c/button (assoc item-attrs :role "menuitem" :data-action id
                                      :on-click #(do (dismiss! nil) (on-select))) label])])]
    (finally (cancel!))))
