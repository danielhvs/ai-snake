(ns game.render
  "Turning a world into the text you see.

  `render` is pure: world in, string out, no printing and no escape
  codes. Whoever owns the terminal decides what to do with the string.

  Cells are drawn two characters wide because terminal characters are
  about twice as tall as they are wide, so a one-character cell would
  make the grid look squashed."
  (:require [clojure.string :as str]
            [ecs.core :as ecs]
            [game.components :as c]))

(def glyphs
  {:head "██" :segment "▓▓" :food "◆◆" :empty "  "})

(defn- occupied
  "A `{[x y] glyph}` map of everything on the board. Later component
  types overwrite earlier ones, so the head is drawn last and wins."
  [world]
  (into {}
        (for [[ckey kind] [[:food :food] [:segment :segment] [:snake-head :head]]
              id          (ecs/entities-with world ckey)]
          [(c/cell world id) (glyphs kind)])))

(defn render
  "The whole screen as one string: the grid in a box, then the score,
  then `game over` once the snake has crashed."
  [world]
  (let [{:keys [w h]} (:grid world)
        pieces        (occupied world)
        edge          (str/join (repeat (* 2 w) "─"))
        row           (fn [y]
                        (str "│"
                             (str/join (for [x (range w)]
                                         (pieces [x y] (:empty glyphs))))
                             "│"))]
    (str "┌" edge "┐\n"
         (str/join "\n" (map row (range h))) "\n"
         "└" edge "┘\n"
         "score " (:score world) "\n"
         (when (:game-over world) "game over\n"))))
