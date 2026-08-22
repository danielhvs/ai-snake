(ns game.render
  "Turning a world into something to draw.

  `cells` is the single source of truth and it is pure: world in, a
  vector of `{:col :row :text :fg}` out, in painting order, so whatever
  comes later covers whatever came before. `game.main` hands those to
  Lanterna; `render` paints them into a plain string for tests and for
  debugging at the REPL.

  Cells are drawn two characters wide because terminal characters are
  about twice as tall as they are wide, so a one-character cell would
  make the grid look squashed."
  (:require [clojure.string :as str]
            [ecs.core :as ecs]
            [game.components :as c]))

(def glyphs
  {:head "██" :segment "▓▓" :food "◆◆" :bad-food "◇◇" :hole "◎◎"})

(def palette
  {:head :cyan :segment :green :food :red :bad-food :yellow :hole :magenta
   :frame :white :score :yellow :game-over :red})

(def blank
  "An empty grid square. The screen only redraws cells that changed, so
  blanks have to be drawn as deliberately as pieces - without them the
  snake would smear across the board."
  "  ")

(defn- piece
  [kind col row]
  {:col col :row row :text (glyphs kind) :fg (palette kind)})

(defn- pieces
  "Everything standing on the grid, holes first and the head last so the
  head wins any overlap - you can see yourself entering a hole. A head that has left the grid is dropped: it
  crashed, and there is no cell to draw it in."
  [world]
  (let [{:keys [w h]} (:grid world)]
    (for [[ckey kind] [[:hole :hole] [:food :food] [:bad-food :bad-food]
                       [:segment :segment] [:snake-head :head]]
          id          (ecs/entities-with world ckey)
          :let        [[x y] (c/cell world id)]
          :when       (and (< -1 x w) (< -1 y h))]
      (piece kind (inc (* 2 x)) (inc y)))))

(defn cells
  "The whole screen as positioned, colored runs of text."
  [world]
  (let [{:keys [w h]} (:grid world)
        edge          (str/join (repeat (* 2 w) "─"))
        frame         (:frame palette)]
    (cond-> (-> [{:col 0 :row 0 :text (str "┌" edge "┐") :fg frame}]
                (into (for [y   (range h)
                            col [0 (inc (* 2 w))]]
                        {:col col :row (inc y) :text "│" :fg frame}))
                (into (for [y (range h)]
                        {:col 1 :row (inc y)
                         :text (str/join (repeat w blank)) :fg :default}))
                (conj {:col 0 :row (inc h) :text (str "└" edge "┘") :fg frame})
                (into (pieces world))
                (conj {:col 0 :row (+ h 2)
                       :text (str "score " (:score world)) :fg (:score palette)}))
      (:game-over world)
      (conj {:col 0 :row (+ h 3) :text "game over" :fg (:game-over palette)}))))

(defn paint
  "Flatten cells onto a blank canvas and return it as one string.
  Trailing blanks are trimmed, so a line is as long as its content."
  [cells]
  (let [rows   (inc (reduce max 0 (map :row cells)))
        width  (reduce max 0 (map #(+ (:col %) (count (:text %))) cells))
        canvas (vec (repeat rows (vec (repeat width \space))))]
    (->> cells
         (reduce (fn [cv {:keys [col row text]}]
                   (reduce (fn [cv [i ch]] (assoc-in cv [row (+ col i)] ch))
                           cv
                           (map-indexed vector text)))
                 canvas)
         (map #(str/replace (apply str %) #"\s+$" ""))
         (str/join "\n")
         (#(str % "\n")))))

(defn render
  "The whole screen as one string."
  [world]
  (paint (cells world)))
