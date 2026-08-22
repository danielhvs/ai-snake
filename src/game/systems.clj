(ns game.systems
  "The rules of snake, one pure `(fn [world dt] -> world)` per rule.

  Nothing here reads a clock, a keyboard or a random number generator:
  input arrives as `:pending-input` on the world and randomness comes
  from `:seed`, so every rule is testable by handing it a world."
  (:require [ecs.core :as ecs]
            [game.components :as c]))

(def points-per-food 10)

(def min-length
  "The size the snake starts at, and the smallest it can be bitten down
  to. Losing a cell at this size is fatal rather than survivable."
  3)

(def hole-delay
  "Ticks between one hole being used and the next one appearing. At the
  usual frame rate that is about five seconds of no hole at all, which
  is what makes a hole worth crossing the board for."
  40)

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
    (-> (cond-> aged
          (> (:length world) 1)
          (-> (ecs/spawn {:position (c/position x y) :segment (c/segment 0)}) first))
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

(defn shrink
  "Bite bad fruit and lose a cell. Bitten down to `min-length` there is
  no cell left to spare, so the snake starts dying instead - `die` then
  takes it apart on screen before the game ends."
  [world _dt]
  (let [head (c/cell world (c/head-id world))]
    (reduce (fn [w id]
              (let [w (ecs/despawn w id)]
                (if (> (:length w) min-length)
                  (update w :length dec)
                  (assoc w :dying true))))
            world
            (filter #(= head (c/cell world %)) (ecs/entities-with world :bad-food)))))

(defn die
  "Take a dying snake apart one cell per tick, tail first, and call the
  game over once there is nothing left of it. Every other rule is frozen
  while this runs, so what the player sees is their snake unravelling."
  [world _dt]
  (if-not (:dying world)
    world
    (let [segments (ecs/entities-with world :segment)
          head     (c/head-id world)]
      (cond
        (seq segments) (-> (ecs/despawn world
                                        (apply max-key
                                               #(:age (ecs/get-component world % :segment))
                                               segments))
                           (update :length dec))
        head           (-> (ecs/despawn world head) (assoc :length 0))
        :else          (assoc world :game-over true)))))

(defn- next-seed
  "One step of a 64 bit linear congruential generator."
  [seed]
  (unchecked-add (unchecked-multiply (long seed) 6364136223846793005) 1442695040888963407))

(defn- roll
  "A number in `[0 n)` plus the seed to roll with next time."
  [seed n]
  (let [s (next-seed seed)]
    [s (mod (unsigned-bit-shift-right s 17) n)]))

(defn- free-cells
  "Every cell nothing is standing on, in a stable order so a seed always
  picks the same one."
  [world]
  (let [{:keys [w h]} (:grid world)
        taken         (into (c/snake-cells world)
                            (map #(c/cell world %))
                            (concat (ecs/entities-with world :food)
                                    (ecs/entities-with world :bad-food)
                                    (ecs/entities-with world :hole)))]
    (vec (for [y (range h) x (range w) :when (not (taken [x y]))] [x y]))))

(defn spawn-food
  "Put one piece of food on a free cell whenever the board has none."
  [world _dt]
  (if (seq (ecs/entities-with world :food))
    world
    (let [free (free-cells world)]
      (if (empty? free)
        world
        (let [[seed i] (roll (:seed world) (count free))
              [x y]    (free i)]
          (-> (first (ecs/spawn world {:position (c/position x y) :food true}))
              (assoc :seed seed)))))))

(defn spawn-bad-food
  "Keep exactly one bad fruit on the board, the way `spawn-food` keeps
  exactly one meal."
  [world _dt]
  (if (seq (ecs/entities-with world :bad-food))
    world
    (let [free (free-cells world)]
      (if (empty? free)
        world
        (let [[seed i] (roll (:seed world) (count free))
              [x y]    (free i)]
          (-> (first (ecs/spawn world {:position (c/position x y) :bad-food true}))
              (assoc :seed seed)))))))

(defn teleport
  "Step into a hole and come out somewhere else. The hole is used up,
  the body stays where it was and follows the head through over the
  next few moves, and the exit is always a free cell - a teleport you
  could not avoid should not be what kills you."
  [world _dt]
  (let [head (c/head-id world)
        hole (first (filter #(= (c/cell world %) (c/cell world head))
                            (ecs/entities-with world :hole)))]
    (if-not hole
      world
      (let [free (free-cells world)]
        (cond-> (assoc (ecs/despawn world hole) :hole-countdown hole-delay)
          (seq free)
          (as-> w (let [[seed i] (roll (:seed w) (count free))
                        [x y]    (free i)]
                    (-> (ecs/add-component w head :position (c/position x y))
                        (assoc :seed seed)))))))))

(defn spawn-hole
  "Count down to the next hole, and open one when the count runs out.
  Only ever one hole at a time: while it sits there the countdown waits."
  [world _dt]
  (if (seq (ecs/entities-with world :hole))
    world
    (let [left (dec (:hole-countdown world hole-delay))]
      (if (pos? left)
        (assoc world :hole-countdown left)
        (let [free (free-cells world)]
          (if (empty? free)
            (assoc world :hole-countdown hole-delay)
            (let [[seed i] (roll (:seed world) (count free))
                  [x y]    (free i)]
              (-> (first (ecs/spawn world {:position (c/position x y) :hole true}))
                  (assoc :seed seed :hole-countdown hole-delay)))))))))

(defn detect-collision
  "End the game when the head leaves the grid or bites the body."
  [world _dt]
  (let [[x y]         (c/cell world (c/head-id world))
        {:keys [w h]} (:grid world)
        body          (into #{} (map #(c/cell world %)) (ecs/entities-with world :segment))]
    (cond-> world
      (or (not (< -1 x w)) (not (< -1 y h)) (body [x y]))
      (assoc :game-over true))))

(defn- unless-dying
  "Freeze a rule once the snake is dying. The board should hold still
  while it unravels: no steering, no moving, no fresh fruit."
  [system]
  (fn [world dt]
    (if (:dying world) world (system world dt))))

(def pipeline
  "Order matters: turn, step, fall through any hole, swallow whatever is
  underfoot, restock the board, then check for a crash. Teleporting
  before the crash check is the point - a hole is an escape, not a
  wall. `die` is the one rule that runs only while dying."
  (conj (mapv unless-dying [apply-input move teleport eat shrink
                            spawn-food spawn-bad-food spawn-hole])
        die
        (unless-dying detect-collision)))

(defn new-game
  "A world ready to `ecs/tick`: snake in the middle, one piece of food
  on the board, every rule wired into the pipeline."
  [opts]
  (reduce ecs/add-system
          (-> (c/new-world opts)
              (spawn-food 0)
              (spawn-bad-food 0)
              (assoc :hole-countdown hole-delay))
          pipeline))
