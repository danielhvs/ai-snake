(ns game.main
  "The only impure namespace: it owns the screen and the clock.

  All it does is drive the pure parts - fold the keys pressed since the
  last frame onto the world, `ecs/tick` the world, draw `render/cells`
  of the world."
  (:require [ecs.core :as ecs]
            [game.input :as input]
            [game.render :as render]
            [game.systems :as sys]
            [lanterna.screen :as screen]
            [lanterna.terminal :as terminal])
  (:import (com.googlecode.lanterna.screen Screen))
  (:gen-class))

(def tick-ms 120)

(def death-ms
  "Frames run slower while the snake unravels. At the normal rate the
  whole animation is over in a third of a second, too fast to read as
  anything but a glitch."
  250)

(defn- draw!
  "Never `screen/clear` here. Clearing sets Lanterna's full-redraw hint,
  which rewrites every cell of the terminal each frame and flickers.
  `cells` covers the whole board, blanks included, so redrawing diffs
  against the last frame and only touches what actually moved."
  [scr world]
  (doseq [{:keys [col row text fg]} (render/cells world)]
    (screen/put-string scr col row text {:fg fg}))
  (screen/redraw scr))

(defn- hide-cursor!
  "Park the cursor nowhere. Left alone it sits at 0,0, blinking on top
  of the frame's corner. Lanterna reads a nil position as hidden, and
  the wrapper's move-cursor cannot express that."
  [^Screen scr]
  (.setCursorPosition scr nil))

(defn- keys-pressed
  "Everything typed since the last frame. Lanterna buffers keypresses,
  so drain the buffer rather than reading a single one."
  [scr]
  (take-while some? (repeatedly #(screen/get-key scr))))

(defn- play
  "One frame per `tick-ms`. Returns the world the game ended on."
  [scr world]
  (loop [world world]
    (draw! scr world)
    (Thread/sleep (if (:dying world) death-ms tick-ms))
    (let [pressed (input/resolve-keys (keys-pressed scr))]
      (cond
        ;; hold the last frame up until a key, so the crash is visible
        (:game-over world) (do (screen/get-key-blocking scr) world)
        (= :quit pressed)  world
        :else              (recur (ecs/tick (cond-> world
                                              pressed (assoc :pending-input pressed))
                                            (/ tick-ms 1000.0)))))))

(defn- fit
  "The biggest grid the terminal has room for, within playable bounds.
  Two columns per cell, plus the frame; four rows go to frame, score
  and the game over line."
  [[cols rows]]
  {:w (-> (quot (- (or cols 82) 2) 2) (max 10) (min 40))
   :h (-> (- (or rows 16) 4) (max 8) (min 24))})

(defn -main [& _args]
  (let [scr (screen/terminal-screen (terminal/get-terminal :text))]
    (screen/start scr)
    (hide-cursor! scr)
    (let [world (try
                  (play scr (sys/new-game (assoc (fit (screen/get-size scr))
                                                 :seed (System/currentTimeMillis))))
                  (finally (screen/stop scr)))]
      (println "final score" (:score world)))))
