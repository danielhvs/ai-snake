(ns game.systems-test
  (:require [clojure.set]
            [clojure.test :refer [deftest is testing]]
            [ecs.core :as ecs]
            [game.components :as c]
            [game.systems :as sys]))

(defn- mk
  "A hand-built world. Positions are [x y] pairs; segments are listed
  head-first, so the first one is the cell right behind the head."
  [{:keys [w h length seed head dir segments food bad hole countdown]
    :or   {w 10 h 10 length 3 seed 1 head [5 5] dir :right}}]
  (let [world     (cond-> (assoc (ecs/create-world)
                                 :grid {:w w :h h} :length length :seed seed :score 0)
                    countdown (assoc :hole-countdown countdown))
        [world _] (ecs/spawn world {:position   {:x (head 0) :y (head 1)}
                                    :snake-head true
                                    :direction  dir})
        world     (reduce (fn [wo [age [x y]]]
                            (first (ecs/spawn wo {:position {:x x :y y}
                                                  :segment  {:age age}})))
                          world
                          (map-indexed vector segments))
        world     (if food
                    (first (ecs/spawn world {:position {:x (food 0) :y (food 1)}
                                             :food true}))
                    world)
        world     (if bad
                    (first (ecs/spawn world {:position {:x (bad 0) :y (bad 1)}
                                             :bad-food true}))
                    world)]
    (if hole
      (first (ecs/spawn world {:position {:x (hole 0) :y (hole 1)} :hole true}))
      world)))

(defn- head-pos [world]
  (let [{:keys [x y]} (ecs/get-component world (c/head-id world) :position)]
    [x y]))

(defn- body-cells
  "Segment positions, oldest last, so the shape is easy to read in a test."
  [world]
  (->> (ecs/entities-with world :segment)
       (map (fn [id] [(:age (ecs/get-component world id :segment))
                      (let [{:keys [x y]} (ecs/get-component world id :position)] [x y])]))
       (sort-by first)
       (mapv second)))

(defn- bad-cells [world]
  (->> (ecs/entities-with world :bad-food)
       (map #(let [{:keys [x y]} (ecs/get-component world % :position)] [x y]))
       set))

(defn- hole-cells [world]
  (->> (ecs/entities-with world :hole)
       (map #(let [{:keys [x y]} (ecs/get-component world % :position)] [x y]))
       set))

(defn- food-cells [world]
  (->> (ecs/entities-with world :food)
       (map #(let [{:keys [x y]} (ecs/get-component world % :position)] [x y]))
       set))

;; ---------------------------------------------------------------- input

(deftest apply-input-test
  (testing "a pending key turns the head and is consumed"
    (let [w (-> (mk {:dir :right}) (assoc :pending-input :up) (sys/apply-input 1))]
      (is (= :up (ecs/get-component w (c/head-id w) :direction)))
      (is (nil? (:pending-input w)))))

  (testing "a 180 degree turn is ignored, the snake keeps going"
    (let [w (-> (mk {:dir :right}) (assoc :pending-input :left) (sys/apply-input 1))]
      (is (= :right (ecs/get-component w (c/head-id w) :direction)))
      (is (nil? (:pending-input w)))))

  (testing "no key pressed changes nothing"
    (let [w (mk {:dir :down})]
      (is (= w (sys/apply-input w 1))))))

;; --------------------------------------------------------------- moving

(deftest move-test
  (testing "the head advances one cell in its direction"
    (is (= [6 5] (head-pos (sys/move (mk {:head [5 5] :dir :right}) 1))))
    (is (= [5 4] (head-pos (sys/move (mk {:head [5 5] :dir :up}) 1))))
    (is (= [5 6] (head-pos (sys/move (mk {:head [5 5] :dir :down}) 1))))
    (is (= [4 5] (head-pos (sys/move (mk {:head [5 5] :dir :left}) 1)))))

  (testing "the body follows: a new segment fills the cell the head left"
    (let [w (sys/move (mk {:head [5 5] :dir :right :length 3
                           :segments [[4 5] [3 5]]}) 1)]
      (is (= [6 5] (head-pos w)))
      (is (= [[5 5] [4 5]] (body-cells w)))))

  (testing "length caps the body, so the tail cell is freed every move"
    (let [w (-> (mk {:head [5 5] :dir :right :length 3 :segments [[4 5] [3 5]]})
                (sys/move 1)
                (sys/move 1))]
      (is (= [7 5] (head-pos w)))
      (is (= [[6 5] [5 5]] (body-cells w)))))

  (testing "a snake shrunk to one cell is just a head, with no body"
    (let [w (sys/move (mk {:head [5 5] :dir :right :length 1 :segments [[4 5]]}) 1)]
      (is (= [6 5] (head-pos w)))
      (is (= [] (body-cells w)))))

  (testing "a snake of two is a head and one cell behind it"
    (let [w (sys/move (mk {:head [5 5] :dir :right :length 2 :segments [[4 5]]}) 1)]
      (is (= [[5 5]] (body-cells w)))))

  (testing "a longer snake keeps one more cell"
    (let [w (sys/move (mk {:head [5 5] :dir :right :length 4
                           :segments [[4 5] [3 5]]}) 1)]
      (is (= [[5 5] [4 5] [3 5]] (body-cells w))))))

;; --------------------------------------------------------------- eating

(deftest eat-test
  (testing "landing on food removes it, lengthens the snake and scores"
    (let [w (sys/eat (mk {:head [5 5] :length 3 :food [5 5]}) 1)]
      (is (= #{} (food-cells w)))
      (is (= 4 (:length w)))
      (is (= 10 (:score w)))))

  (testing "food elsewhere is left alone"
    (let [w (mk {:head [5 5] :length 3 :food [1 1]})]
      (is (= w (sys/eat w 1))))))

;; ---------------------------------------------------------- food spawning

(deftest spawn-food-test
  (testing "food appears when there is none, inside the grid"
    (let [w         (sys/spawn-food (mk {:w 8 :h 6 :head [4 3] :segments [[3 3]]}) 1)
          [[x y]]   (seq (food-cells w))]
      (is (= 1 (count (food-cells w))))
      (is (< -1 x 8))
      (is (< -1 y 6))))

  (testing "food never lands on the snake"
    (let [free  [[0 0]]
          cells (for [x (range 3) y (range 3) :when (not= [x y] [0 0])] [x y])
          w     (sys/spawn-food (mk {:w 3 :h 3 :head (first cells)
                                     :segments (rest cells)}) 1)]
      (is (= (set free) (food-cells w)))))

  (testing "the same seed always places food in the same cell"
    (let [place #(food-cells (sys/spawn-food (mk {:seed %}) 1))]
      (is (= (place 7) (place 7)))
      (is (not= (place 7) (place 99)))))

  (testing "spawning advances the seed, so the next one differs"
    (let [w (sys/spawn-food (mk {:seed 7}) 1)]
      (is (not= 7 (:seed w)))))

  (testing "existing food is left where it is"
    (let [w (mk {:food [2 2]})]
      (is (= w (sys/spawn-food w 1))))))

;; ------------------------------------------------------------- collisions

(deftest detect-collision-test
  (testing "open ground is not game over"
    (is (nil? (:game-over (sys/detect-collision (mk {:head [5 5]}) 1)))))

  (testing "every wall ends the game"
    (doseq [head [[-1 5] [10 5] [5 -1] [5 10]]]
      (is (true? (:game-over (sys/detect-collision (mk {:w 10 :h 10 :head head}) 1)))
          (str "wall at " head))))

  (testing "biting your own body ends the game"
    (let [w (mk {:head [4 5] :segments [[4 5] [3 5]]})]
      (is (true? (:game-over (sys/detect-collision w 1))))))

  (testing "food is safe to walk onto"
    (let [w (mk {:head [5 5] :food [5 5]})]
      (is (nil? (:game-over (sys/detect-collision w 1)))))))

;; -------------------------------------------------------------- new game

(deftest shrink-test
  (testing "biting bad fruit removes it and costs a cell"
    (let [w (sys/shrink (mk {:head [5 5] :length 5 :bad [5 5]}) 1)]
      (is (= #{} (bad-cells w)))
      (is (= 4 (:length w)))
      (is (nil? (:dying w)))
      (is (nil? (:game-over w)))))

  (testing "a snake can shrink down to the starting length, no further"
    (is (= 4 (:length (sys/shrink (mk {:head [5 5] :length 5 :bad [5 5]}) 1))))
    (is (= sys/min-length
           (:length (sys/shrink (mk {:head [5 5] :length 4 :bad [5 5]}) 1)))))

  (testing "biting at the floor starts the snake dying, it is not over yet"
    (let [w (sys/shrink (mk {:head [5 5] :length sys/min-length :bad [5 5]}) 1)]
      (is (true? (:dying w)))
      (is (nil? (:game-over w)))
      (is (= sys/min-length (:length w)))
      (is (= #{} (bad-cells w)))))

  (testing "the score is untouched either way"
    (is (= 0 (:score (sys/shrink (mk {:head [5 5] :bad [5 5]}) 1)))))

  (testing "bad fruit elsewhere is left alone"
    (let [w (mk {:head [5 5] :bad [1 1]})]
      (is (= w (sys/shrink w 1)))))

  (testing "good food is not bad fruit"
    (let [w (mk {:head [5 5] :length 3 :food [5 5]})]
      (is (= w (sys/shrink w 1))))))

(deftest die-test
  (let [dying (fn [] (assoc (mk {:head [5 5] :length 3 :segments [[4 5] [3 5]]})
                            :dying true))
        cells (fn [w] (+ (count (ecs/entities-with w :snake-head))
                         (count (ecs/entities-with w :segment))))]

    (testing "a live snake is left alone"
      (let [w (mk {:head [5 5] :segments [[4 5]]})]
        (is (= w (sys/die w 1)))))

    (testing "one cell disappears per tick, tail first"
      (let [w (sys/die (dying) 1)]
        (is (= 2 (cells w)))
        (is (= [[4 5]] (body-cells w)))
        (is (= 2 (:length w)))))

    (testing "the head is the last thing to go"
      (let [w (nth (iterate #(sys/die % 1) (dying)) 2)]
        (is (= 1 (cells w)))
        (is (= [5 5] (head-pos w)))))

    (testing "the whole snake empties out, then the game is over"
      (let [frames (take 5 (iterate #(sys/die % 1) (dying)))]
        (is (= [3 2 1 0 0] (map cells frames)))
        (is (= [nil nil nil nil true] (map :game-over frames)))))))

(deftest dying-freezes-the-game-test
  (let [w      (assoc (sys/new-game {:w 20 :h 12 :seed 42}) :dying true)
        head   (c/head-id w)
        before (ecs/get-component w head :position)
        after  (ecs/tick (assoc w :pending-input :up) 1)]

    (testing "the snake stops moving and stops steering while it dies"
      (is (= before (ecs/get-component after head :position)))
      (is (= :right (ecs/get-component after head :direction))))

    (testing "nothing new appears on a board that is already lost"
      (is (= (food-cells w) (food-cells after)))
      (is (= (bad-cells w) (bad-cells after)))
      (is (= (hole-cells w) (hole-cells after))))

    (testing "but the body is still emptying out"
      (is (= 1 (count (ecs/entities-with after :segment)))))))

(deftest spawn-bad-food-test
  (testing "bad fruit appears when the board has none"
    (let [w (sys/spawn-bad-food (mk {:w 8 :h 6 :head [4 3]}) 1)]
      (is (= 1 (count (bad-cells w))))))

  (testing "it never lands on the snake, the food or a hole"
    (dotimes [seed 25]
      (let [w      (sys/spawn-bad-food (mk {:w 6 :h 5 :seed seed :head [3 2]
                                            :segments [[2 2]] :food [0 0]
                                            :hole [5 4]}) 1)
            [cell] (seq (bad-cells w))]
        (is (not (contains? (set (body-cells w)) cell)))
        (is (not (contains? (food-cells w) cell)))
        (is (not (contains? (hole-cells w) cell)))
        (is (not= (head-pos w) cell)))))

  (testing "the same seed always places it in the same cell"
    (let [place #(bad-cells (sys/spawn-bad-food (mk {:seed %}) 1))]
      (is (= (place 7) (place 7)))
      (is (not= (place 7) (place 99)))))

  (testing "existing bad fruit is left where it is"
    (let [w (mk {:bad [2 2]})]
      (is (= w (sys/spawn-bad-food w 1)))))

  (testing "food and bad fruit never share a cell"
    (dotimes [seed 25]
      (let [w (-> (mk {:w 4 :h 3 :seed seed :head [0 0]})
                  (sys/spawn-food 1)
                  (sys/spawn-bad-food 1))]
        (is (empty? (clojure.set/intersection (food-cells w) (bad-cells w))))))))

(deftest teleport-test
  (testing "stepping into a hole moves the head and swallows the hole"
    (let [before (mk {:head [5 5] :segments [[4 5]] :hole [5 5]})
          after  (sys/teleport before 1)]
      (is (= #{} (hole-cells after)))
      (is (not= [5 5] (head-pos after)))))

  (testing "the exit is inside the grid and on a free cell"
    (dotimes [seed 25]
      (let [w (sys/teleport (mk {:w 6 :h 5 :seed seed :head [3 2]
                                 :segments [[2 2] [1 2]] :food [0 0] :hole [3 2]}) 1)
            [x y] (head-pos w)]
        (is (< -1 x 6))
        (is (< -1 y 5))
        (is (not (contains? (set (body-cells w)) [x y])))
        (is (not (contains? (food-cells w) [x y]))))))

  (testing "the same seed always exits in the same cell"
    (let [exit #(head-pos (sys/teleport (mk {:seed % :hole [5 5]}) 1))]
      (is (= (exit 7) (exit 7)))
      (is (not= (exit 7) (exit 99)))))

  (testing "using a hole restarts the countdown to the next one"
    (let [w (sys/teleport (mk {:hole [5 5] :countdown 1}) 1)]
      (is (= sys/hole-delay (:hole-countdown w)))))

  (testing "a hole elsewhere on the board does nothing"
    (let [w (mk {:head [5 5] :hole [1 1]})]
      (is (= w (sys/teleport w 1)))))

  (testing "no hole, nothing happens"
    (let [w (mk {:head [5 5]})]
      (is (= w (sys/teleport w 1))))))

(deftest spawn-hole-test
  (testing "the countdown ticks down while the board has no hole"
    (let [w (sys/spawn-hole (mk {:countdown 5}) 1)]
      (is (= 4 (:hole-countdown w)))
      (is (= #{} (hole-cells w)))))

  (testing "at zero a hole appears and the countdown restarts"
    (let [w (sys/spawn-hole (mk {:countdown 1}) 1)]
      (is (= 1 (count (hole-cells w))))
      (is (= sys/hole-delay (:hole-countdown w)))))

  (testing "the hole never lands on the snake or the food"
    (dotimes [seed 25]
      (let [w     (sys/spawn-hole (mk {:w 6 :h 5 :seed seed :countdown 1
                                       :head [3 2] :segments [[2 2]] :food [0 0]}) 1)
            [cell] (seq (hole-cells w))]
        (is (not (contains? (set (body-cells w)) cell)))
        (is (not (contains? (food-cells w) cell)))
        (is (not= (head-pos w) cell)))))

  (testing "one hole at a time: the countdown is frozen while it sits there"
    (let [w (mk {:hole [1 1] :countdown 3})]
      (is (= w (sys/spawn-hole w 1)))))

  (testing "a world that never set a countdown still gets holes"
    (let [w (nth (iterate #(sys/spawn-hole % 1) (mk {})) sys/hole-delay)]
      (is (= 1 (count (hole-cells w)))))))

(deftest new-game-test
  (let [w (sys/new-game {:w 20 :h 12 :seed 42})]

    (testing "starts with a head, a body and one piece of food"
      (is (some? (c/head-id w)))
      (is (= 2 (count (body-cells w))))
      (is (= 1 (count (food-cells w)))))

    (testing "starts with one bad fruit on the board"
      (is (= 1 (count (bad-cells w)))))

    (testing "starts with no hole, one is on its way"
      (is (= #{} (hole-cells w)))
      (is (= sys/hole-delay (:hole-countdown w))))

    (testing "starts alive, scoreless and moving"
      (is (nil? (:game-over w)))
      (is (= 0 (:score w)))
      (is (keyword? (ecs/get-component w (c/head-id w) :direction))))

    (testing "the pipeline is wired up, so ticking plays the game"
      (let [w' (ecs/tick w 1)]
        (is (not= (head-pos w) (head-pos w')))
        (is (nil? (:game-over w')))))))
