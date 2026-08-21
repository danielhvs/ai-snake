(ns game.systems-test
  (:require [clojure.test :refer [deftest is testing]]
            [ecs.core :as ecs]
            [game.components :as c]
            [game.systems :as sys]))

(defn- mk
  "A hand-built world. Positions are [x y] pairs; segments are listed
  head-first, so the first one is the cell right behind the head."
  [{:keys [w h length seed head dir segments food]
    :or   {w 10 h 10 length 3 seed 1 head [5 5] dir :right}}]
  (let [world     (-> (ecs/create-world)
                      (assoc :grid {:w w :h h} :length length :seed seed :score 0))
        [world _] (ecs/spawn world {:position   {:x (head 0) :y (head 1)}
                                    :snake-head true
                                    :direction  dir})
        world     (reduce (fn [wo [age [x y]]]
                            (first (ecs/spawn wo {:position {:x x :y y}
                                                  :segment  {:age age}})))
                          world
                          (map-indexed vector segments))]
    (if food
      (first (ecs/spawn world {:position {:x (food 0) :y (food 1)} :food true}))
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

(deftest new-game-test
  (let [w (sys/new-game {:w 20 :h 12 :seed 42})]

    (testing "starts with a head, a body and one piece of food"
      (is (some? (c/head-id w)))
      (is (= 2 (count (body-cells w))))
      (is (= 1 (count (food-cells w)))))

    (testing "starts alive, scoreless and moving"
      (is (nil? (:game-over w)))
      (is (= 0 (:score w)))
      (is (keyword? (ecs/get-component w (c/head-id w) :direction))))

    (testing "the pipeline is wired up, so ticking plays the game"
      (let [w' (ecs/tick w 1)]
        (is (not= (head-pos w) (head-pos w')))
        (is (nil? (:game-over w')))))))
