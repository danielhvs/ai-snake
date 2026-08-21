(ns game.main
  "The only impure namespace: it owns the terminal and the clock.

  All it does is drive the pure parts - poll a key onto the world,
  `ecs/tick` the world, print `render` of the world."
  (:require [ecs.core :as ecs]
            [game.input :as input]
            [game.render :as render]
            [game.systems :as sys])
  (:gen-class))

(def tick-ms 120)

(def ^:private ansi
  {:clear "\u001b[2J" :home "\u001b[H" :hide "\u001b[?25l" :show "\u001b[?25h"})

(defn- draw! [world]
  (print (:home ansi) (render/render world))
  (flush))

(defn- play
  "One frame per `tick-ms`: read the keyboard, advance the world, draw."
  [world]
  (loop [world world]
    (draw! world)
    (Thread/sleep tick-ms)
    (let [pressed (input/poll)]
      (cond
        (= :quit pressed)  world
        (:game-over world) world
        :else              (recur (ecs/tick (cond-> world
                                              (keyword? pressed) (assoc :pending-input pressed))
                                            (/ tick-ms 1000.0)))))))

(defn -main [& _args]
  (input/raw-mode!)
  (print (:clear ansi) (:hide ansi))
  (try
    (let [world (play (sys/new-game {:w 30 :h 16 :seed (System/currentTimeMillis)}))]
      (draw! world)
      (println "\r\nfinal score" (:score world)))
    (finally
      (print (:show ansi))
      (flush)
      (input/cooked-mode!))))
