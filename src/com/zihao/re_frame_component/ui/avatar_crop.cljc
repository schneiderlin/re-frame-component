(ns com.zihao.re-frame-component.ui.avatar-crop)

(defn centered [width height]
  (let [side (min width height)]
    {:width width :height height :side side :x (/ (- width side) 2) :y (/ (- height side) 2)}))

(defn transform
  "Keep the source pixel under the gesture anchor. Points are fractions of the viewport."
  [{:keys [width height x y side] :as crop} [ax ay] [bx by] scale]
  (let [limit (min width height)
        size (min limit (max (min 128 limit) (/ limit 8) (/ side scale)))
        origin (fn [length start a b]
                 (max 0 (min (- length size) (- (+ start (* side a)) (* size b)))))]
    (assoc crop :side size :x (origin width x ax bx) :y (origin height y ay by))))
