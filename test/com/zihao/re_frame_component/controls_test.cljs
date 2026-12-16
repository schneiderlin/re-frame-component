(ns com.zihao.re-frame-component.controls-test
  (:require [cljs.test :refer [deftest is]]
            [com.zihao.re-frame-component.interface.controls :as control]))

(deftest only-explicit-submit-buttons-submit
  (is (= "button" (get-in (control/button {:on-click identity}) [1 :type])))
  (is (= "submit" (get-in (control/button {:type "submit"}) [1 :type]))))

(deftest file-selection-survives-reset-and-can-repeat
  (let [picked (atom [])
        change (get-in (control/file-picker {:on-files #(swap! picked conj %)}) [1 :on-change])
        input #js {:value "" :files #js []}]
    (change #js {:currentTarget input})
    (dotimes [_ 2]
      (set! (.-files input) #js ["a" "b"])
      (set! (.-value input) "a")
      (change #js {:currentTarget input})
      (is (= "" (.-value input)))
      (set! (.-length (.-files input)) 0))
    (is (= [["a" "b"] ["a" "b"]] @picked))))
