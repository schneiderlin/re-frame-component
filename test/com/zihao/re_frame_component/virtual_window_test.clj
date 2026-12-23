(ns com.zihao.re-frame-component.virtual-window-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.re-frame-component.interface.virtual-window :as window]))

(deftest viewport-maps-to-display-items-not-tool-counts
  (let [parts [[0 40 0 1600] [40 41 1608 32] [41 42 1648 280] [42 100 1936 2320]]
        loaded {:start 40 :keys [:collapsed-100-tool-group :long-answer]}
        visible (window/intersected-items parts 1620 1850)
        needed (window/intersected-items parts 1400 1970)]
    (is (= [40 42] visible))
    (is (= [35 43] needed))
    (is (= {:start 35 :limit 12} (window/range-for loaded 100 visible needed 12 96)))
    (is (= loaded (window/range-for loaded 100 visible visible 12 96)))))

(deftest offscreen-rows-retain-their-measured-scroll-space
  (let [first-window (window/remember-heights (sorted-map) 6 [[1 [:long 132]] [2 [:short 23]]])
        second-window (window/remember-heights first-window 6 [[4 [:another 70]]])
        pieces (window/gap-pieces second-window 0 4 0 8 31)]
    ;; 31 + 132 + 23 + 31, plus exactly three internal gaps.
    (is (= 241 (window/gap-height second-window 0 4 8 31)))
    (is (= [1 2] (window/intersected-items pieces 160 170)))
    (is (= [2 3] (window/intersected-items pieces 179 190)))
    (is (= 31 (window/gap-height (window/remember-heights second-window 6 [[4 [:new-key 70]]]) 1 2 8 31)))))

(deftest axis-range-expands-measured-spacers-before-overscan
  (let [axis {:rows [[0 10 0 190 true] [10 11 190 10 false]]
              :known (sorted-map 1 [:tall 100]) :estimated-height 10 :spacing 0}]
    ;; Row 1 ends at 110. The visible span [120,140) grows to [110,150).
    (is (= {:start 2 :limit 4} (window/axis-range nil [120 140] axis 1 10)))
    (is (= {:start 3 :limit 2} (window/axis-range nil [120 140] axis 1 2)))
    (is (nil? (window/axis-range nil [210 230] axis 1 10)))))
