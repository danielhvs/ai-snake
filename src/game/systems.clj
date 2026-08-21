(ns game.systems
  "The rules of snake, one pure `(fn [world dt] -> world)` per rule.

  Nothing here reads a clock, a keyboard or a random number generator:
  input arrives as `:pending-input` on the world and randomness comes
  from `:seed`, so every rule is testable by handing it a world."
  (:require [ecs.core :as ecs]
            [game.components :as c]))

(def points-per-food 10)

(def ^:private opposite
  {:up :down :down :up :left :right :right :left})

(defn apply-input
  "Turn the head toward `:pending-input`, ignoring a 180 degree turn -
  reversing into your own neck is an accident, not a move."
  [world _dt]
  (if-let [want (:pending-input world)]
    (let [id (c/head-id world)]
      (cond-> (dissoc world :pending-input)
        (not= want (opposite (ecs/get-component world id :direction)))
        (ecs/add-component id :direction want)))
    world))

(defn move
  "Step the head one cell and let the body follow: every segment ages by
  one, the oldest one past `:length` is dropped, and a fresh segment
  takes the cell the head just left."
  [world _dt]
  (let [id            (c/head-id world)
        {:keys [x y]} (ecs/get-component world id :position)
        [dx dy]       (c/directions (ecs/get-component world id :direction))
        oldest-kept   (- (:length world) 2)
        aged          (reduce (fn [w sid]
                                (let [age (inc (:age (ecs/get-component w sid :segment)))]
                                  (if (> age oldest-kept)
                                    (ecs/despawn w sid)
                                    (ecs/add-component w sid :segment (c/segment age)))))
                              world
                              (ecs/entities-with world :segment))]
    (-> (first (ecs/spawn aged {:position (c/position x y) :segment (c/segment 0)}))
        (ecs/add-component id :position (c/position (+ x dx) (+ y dy))))))

(defn eat
  "Swallow any food the head is standing on."
  [world _dt]
  (let [head (c/cell world (c/head-id world))]
    (reduce (fn [w fid]
              (-> (ecs/despawn w fid)
                  (update :length inc)
                  (update :score + points-per-food)))
            world
            (filter #(= head (c/cell world %)) (ecs/entities-with world :food)))))

(defn- next-seed
  "One step of a 64 bit linear congruential generator."
  [seed]
  (unchecked-add (unchecked-multiply (long seed) 6364136223846793005) 1442695040888963407))

(defn- roll
  "A number in `[0 n)` plus the seed to roll with next time."
  [seed n]
  (let [s (next-seed seed)]
    [s (mod (unsigned-bit-shift-right s 17) n)]))

(defn spawn-food
  "Put one piece of food on a free cell whenever the board has none."
  [world _dt]
  (if (seq (ecs/entities-with world :food))
    world
    (let [{:keys [w h]} (:grid world)
          taken         (c/snake-cells world)
          free          (vec (for [y (range h) x (range w)
                                   :when (not (taken [x y]))]
                               [x y]))]
      (if (empty? free)
        world
        (let [[seed i] (roll (:seed world) (count free))
              [x y]    (free i)]
          (-> (first (ecs/spawn world {:position (c/position x y) :food true}))
              (assoc :seed seed)))))))

(defn detect-collision
  "End the game when the head leaves the grid or bites the body."
  [world _dt]
  (let [[x y]         (c/cell world (c/head-id world))
        {:keys [w h]} (:grid world)
        body          (into #{} (map #(c/cell world %)) (ecs/entities-with world :segment))]
    (cond-> world
      (or (not (< -1 x w)) (not (< -1 y h)) (body [x y]))
      (assoc :game-over true))))

(def pipeline
  "Order matters: turn, step, swallow, restock, then check for a crash."
  [apply-input move eat spawn-food detect-collision])

(defn new-game
  "A world ready to `ecs/tick`: snake in the middle, one piece of food
  on the board, every rule wired into the pipeline."
  [opts]
  (reduce ecs/add-system
          (spawn-food (c/new-world opts) 0)
          pipeline))
