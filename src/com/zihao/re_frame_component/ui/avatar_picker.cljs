(ns com.zihao.re-frame-component.ui.avatar-picker
  (:require [com.zihao.re-frame-component.interface.controls :as c]
            [com.zihao.re-frame-component.ui.avatar-crop :as crop]
            [reagent.core :as r]))

(defn- point [event]
  (let [rect (.getBoundingClientRect (.-currentTarget event))]
    [(/ (- (.-clientX event) (.-left rect)) (.-width rect))
     (/ (- (.-clientY event) (.-top rect)) (.-height rect))]))

(defn- gesture [points]
  (let [[[x y :as a] [u v :as b]] (vals points)]
    (if b [[(/ (+ x u) 2) (/ (+ y v) 2)] (max 0.001 (js/Math.hypot (- x u) (- y v)))]
        [a 1])))

(defn- crop-area [image crop* label]
  (r/with-let [points (atom {})
               wheel (fn [event]
                       (.preventDefault event)
                       (let [p (point event)]
                         (swap! crop* crop/transform p p (js/Math.exp (* -0.002 (.-deltaY event))))))
               attach (fn [node] (when node (.addEventListener node "wheel" wheel #js {:passive false})) nil)]
    (let [{:keys [x y width height side]} @crop*
          pct #(str (* 100 (/ % side)) "%")]
      [:div {:ref attach :tab-index 0 :aria-label label :role "group"
             :style {:position "relative" :width "min(100%, 40dvh, 320px)" :aspect-ratio "1"
                     :margin-inline "auto" :overflow "hidden" :border-radius "50%" :cursor "grab"
                     :touch-action "none" :user-select "none"}
             :on-pointer-down (fn [e]
                                (when (< (count @points) 2)
                                  (.setPointerCapture (.-currentTarget e) (.-pointerId e))
                                  (swap! points assoc (.-pointerId e) (point e))))
             :on-lost-pointer-capture #(swap! points dissoc (.-pointerId %))
             :on-pointer-move (fn [e]
                                (when (contains? @points (.-pointerId e))
                                  (let [[a d] (gesture @points)
                                        [b next-d] (gesture (swap! points assoc (.-pointerId e) (point e)))]
                                    (swap! crop* crop/transform a b (/ next-d d)))))
             :on-key-down (fn [e]
                            (when-let [delta ({"ArrowLeft" [-0.03 0] "ArrowRight" [0.03 0]
                                               "ArrowUp" [0 -0.03] "ArrowDown" [0 0.03]} (.-key e))]
                              (.preventDefault e)
                              (swap! crop* crop/transform [0 0] delta 1)))}
       [:img {:alt "" :src (.-src image) :draggable false
              :style {:position "absolute" :pointer-events "none" :max-width "none" :max-height "none"
                      :width (pct width) :height (pct height) :left (pct (- x)) :top (pct (- y))}}]])))

(defn- export-png [image {:keys [x y side]}]
  (let [canvas (.createElement js/document "canvas")
        size (min 512 (js/Math.floor side))]
    (set! (.-width canvas) size)
    (set! (.-height canvas) size)
    (let [ctx (.getContext canvas "2d")]
      (set! (.-imageSmoothingQuality ctx) "high")
      (.drawImage ctx image x y side side 0 0 size size))
    (.toDataURL canvas "image/png")))

(defn picker
  "Render props keep presentation and upload out of the cropper. on-change receives a PNG data URL."
  [{:keys [label disabled? dialog-attrs render-trigger render-dialog on-change on-error]}]
  (r/with-let [input (atom nil)
               image* (r/atom nil)
               crop* (r/atom nil)
               url (atom nil)
               close! (fn []
                        (when @url (js/URL.revokeObjectURL @url))
                        (reset! url nil)
                        (reset! image* nil))
               show! (fn [node] (when node (.showModal node)) nil)]
    [:<>
     [c/file-picker
      {:ref #(do (reset! input %) nil) :hidden true :disabled disabled?
       :accept "image/png,image/jpeg,image/webp"
       :on-files (fn [[file]]
                   (close!)
                   (on-error nil)
                   (cond
                     (> (.-size file) (* 10 1024 1024)) (on-error :too-large)
                     (not (#{"image/png" "image/jpeg" "image/webp"} (.-type file))) (on-error :invalid)
                     :else
                     (let [image (js/Image.) src (js/URL.createObjectURL file)]
                       (reset! url src)
                       (set! (.-src image) src)
                       (-> (.decode image)
                           (.then #(when (= src @url)
                                     (reset! crop* (crop/centered (.-naturalWidth image) (.-naturalHeight image)))
                                     (reset! image* image)))
                           (.catch #(when (= src @url) (close!) (on-error :invalid)))))))}]
     (render-trigger #(.click @input))
     (when-let [image @image*]
       (let [{:keys [width height side]} @crop*
             limit (min width height)]
         [:dialog (assoc dialog-attrs :ref show! :aria-label label :on-cancel #(.stopPropagation %)
                         :on-close close! :on-key-down #(when (= "Escape" (.-key %)) (.stopPropagation %)))
          (render-dialog {:preview [crop-area image crop* label]
                          :zoom (/ limit side) :max-zoom (min 8 (max 1 (/ limit 128)))
                          :zoom! #(swap! crop* crop/transform [0.5 0.5] [0.5 0.5] (/ (* % side) limit))
                          :reset! #(reset! crop* (crop/centered width height))
                          :cancel! close!
                          :confirm! #(let [data (export-png image @crop*)] (close!) (on-change data))})]))]
    (finally (close!))))
