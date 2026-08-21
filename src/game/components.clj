(ns game.components
  "The components the snake game is made of, and the world it starts in.

  Every component here is plain data. The snake is not one entity: the
  head is an entity carrying `:snake-head`, `:position` and
  `:direction`, and each body cell is its own entity carrying
  `:position` and `:segment {:age n}`. Age counts moves since that cell
  was the head, so dropping the tail is a matter of dropping the oldest
  segment."
  (:require [ecs.core :as ecs]))

(def directions
  "Unit step per direction, in screen coordinates: y grows downward."
  {:up [0 -1] :down [0 1] :left [-1 0] :right [1 0]})

(defn position [x y] {:x x :y y})

(defn segment [age] {:age age})

(defn head-id
  "The snake's head entity, or nil if the world has no snake."
  [world]
  (first (ecs/entities-with world :snake-head)))

(defn cell
  "The `[x y]` an entity sits on."
  [world id]
  (let [{:keys [x y]} (ecs/get-component world id :position)]
    [x y]))

(defn snake-cells
  "Every cell the snake occupies, head included, as a set."
  [world]
  (into #{}
        (map #(cell world %))
        (into (ecs/entities-with world :snake-head)
              (ecs/entities-with world :segment))))

(defn new-world
  "A fresh grid with a snake in the middle facing right. No systems and
  no food yet - `game.systems/new-game` adds those."
  [{:keys [w h seed length] :or {w 20 h 12 seed 1 length 3}}]
  (let [cx        (quot w 2)
        cy        (quot h 2)
        world     (assoc (ecs/create-world)
                         :grid {:w w :h h} :length length :seed seed :score 0)
        [world _] (ecs/spawn world {:position   (position cx cy)
                                    :snake-head true
                                    :direction  :right})]
    (reduce (fn [wo age]
              (first (ecs/spawn wo {:position (position (- cx age 1) cy)
                                    :segment  (segment age)})))
            world
            (range (dec length)))))
