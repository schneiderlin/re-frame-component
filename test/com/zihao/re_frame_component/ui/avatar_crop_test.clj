(ns com.zihao.re-frame-component.ui.avatar-crop-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.re-frame-component.ui.avatar-crop :as crop]))

(deftest gestures-preserve-the-anchor-and-never-expose-empty-pixels
  (let [initial (crop/centered 1200 800)
        zoomed (crop/transform initial [1/4 3/4] [1/4 3/4] 2)
        bounds (juxt :x :y :side)]
    (is (= [200 0 800] (bounds initial)))
    (is (= [300 300 400] (bounds zoomed)))
    (is (= [0 400 400] (bounds (crop/transform zoomed [0 1] [1 0] 1))))
    (is (= [800 0 400] (bounds (crop/transform zoomed [1 0] [-1 1] 1))))
    (is (= [0 100 80] (bounds (crop/transform (crop/centered 80 280) [0 0] [0 0] 10))))))
