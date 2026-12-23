(ns com.zihao.re-frame-component.interface.virtual-window
  "Windowing for variable-height rows. Indices are zero-based, ends exclusive.
   The caller supplies row estimates and spacing in the same units as measurements.")

(defn remember-heights
  "Keep measured boxes beyond the mounted range. A different key at a known
   index means the axis was reindexed; old offsets can no longer be trusted."
  [known total measured]
  (let [known (if (some (fn [[i [key]]] (when-let [[old-key] (get known i)]
                                         (not= key old-key))) measured)
                (sorted-map)
                (reduce (fn [rows [i]] (dissoc rows i)) known (subseq known >= total)))]
    (into known measured)))

(defn gap-height
  "Height of the spacer, excluding the gap after its last row."
  [known start end spacing estimated-height]
  (reduce (fn [height [_ [_ measured]]] (+ height (- measured estimated-height)))
          (+ (* (- end start) estimated-height) (* (dec (- end start)) spacing))
          (when known (subseq known >= start < end))))

(defn gap-pieces
  "Expand a spacer into measured rows and uniform estimated runs for hit testing.
   The last stride includes the following CSS gap, just like the interior strides."
  [known start end y spacing estimated-height]
  (let [[i offset pieces]
        (reduce (fn [[i y pieces] [at [_ height]]]
                  (let [missing (* (- at i) (+ estimated-height spacing))
                        top (+ y missing)
                        stride (+ height spacing)]
                    [(inc at) (+ top stride)
                     (cond-> pieces
                       (< i at) (conj [i at y missing])
                       true (conj [at (inc at) top stride]))]))
                [start y []] (subseq known >= start < end))]
    (cond-> pieces
      (< i end) (conj [i end offset (* (- end i) (+ estimated-height spacing))]))))

(defn intersected-items
  "Convert measured row boxes and estimated gaps into one interval [start end).
   Each piece is [start end y height]; gaps represent multiple unmounted rows."
  [pieces top bottom]
  (reduce (fn [span [start end y height]]
            (if (and (pos? height) (< y bottom) (> (+ y height) top))
              (let [n (- end start)
                    lo (+ start (max 0 (long (Math/floor (* n (/ (- top y) height))))))
                    hi (+ start (min n (long (Math/ceil (* n (/ (- bottom y) height))))))]
                (if span [(min (first span) lo) (max (second span) hi)] [lo hi]))
              span))
          nil pieces))

(defn range-for
  "Keep a covering range, otherwise give the actual viewport priority over
   overscan. The sizes are delivery budgets, not a guess at what's visible."
  [current total [visible-start visible-end] [wanted-start wanted-end] min-size max-size]
  (when (and visible-start wanted-start)
    (let [limit (min total max-size (max min-size (- wanted-end wanted-start)))
          start (max 0 (min visible-start (max wanted-start (- visible-end limit)) (- total limit)))
          end (+ (:start current 0) (count (:keys current)))]
      (if (and current (<= (:start current) wanted-start)
               (<= wanted-end end) (<= (count (:keys current)) max-size))
        current
        {:start start :limit limit}))))

(defn axis-range
  "Rows are [start end y height spacer?] in viewport coordinates. Include half
   a viewport on either side, but expand only spacers intersecting that area."
  [current [top bottom] {:keys [rows known spacing estimated-height]} min-size max-size]
  (let [overscan (* 0.5 (- bottom top))
        lo (- top overscan)
        hi (+ bottom overscan)
        pieces (mapcat (fn [[start end y height spacer?]]
                         (when (and (< y hi) (> (+ y height) lo))
                           (if (and known spacer?)
                             (gap-pieces known start end y spacing estimated-height)
                             [[start end y height]])))
                       rows)]
    (when-let [wanted (intersected-items pieces lo hi)]
      (range-for current (second (peek rows))
                 (or (intersected-items pieces top bottom) wanted)
                 wanted min-size max-size))))
