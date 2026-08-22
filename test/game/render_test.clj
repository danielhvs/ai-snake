(ns game.render-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.string :as str]
            [ecs.core :as ecs]
            [game.components :as c]
            [game.render :as r]))

(defn- mk
  "A world holding only what the renderer looks at."
  [{:keys [w h score game-over head dir segments food bad hole]
    :or   {w 3 h 2 score 0 dir :right}}]
  (let [world (cond-> (assoc (ecs/create-world) :grid {:w w :h h} :score score)
                game-over (assoc :game-over true))
        world (if head
                (first (ecs/spawn world {:position   (c/position (head 0) (head 1))
                                         :snake-head true
                                         :direction  dir}))
                world)
        world (reduce (fn [wo [age [x y]]]
                        (first (ecs/spawn wo {:position (c/position x y)
                                              :segment  (c/segment age)})))
                      world
                      (map-indexed vector segments))
        world (if food
                (first (ecs/spawn world {:position (c/position (food 0) (food 1))
                                         :food true}))
                world)
        world (if bad
                (first (ecs/spawn world {:position (c/position (bad 0) (bad 1))
                                         :bad-food true}))
                world)]
    (if hole
      (first (ecs/spawn world {:position (c/position (hole 0) (hole 1)) :hole true}))
      world)))

(deftest empty-grid-test
  (testing "an empty grid is a box two columns wide per cell"
    (is (= (str "┌──────┐\n"
                "│      │\n"
                "│      │\n"
                "└──────┘\n"
                "score 0\n")
           (r/render (mk {:w 3 :h 2}))))))

(deftest pieces-test
  (testing "head, body and food each get their own glyph, at their cell"
    (is (= (str "┌──────┐\n"
                "│▓▓██  │\n"
                "│    ◆◆│\n"
                "└──────┘\n"
                "score 0\n")
           (r/render (mk {:w 3 :h 2 :head [1 0] :segments [[0 0]] :food [2 1]})))))

  (testing "the head wins wherever pieces overlap"
    (is (= (str "┌────┐\n"
                "│██  │\n"
                "└────┘\n"
                "score 0\n")
           (r/render (mk {:w 2 :h 1 :head [0 0] :segments [[0 0]] :food [0 0]}))))))

(deftest score-test
  (testing "the score line reports the score"
    (is (str/includes? (r/render (mk {:score 120})) "score 120"))))

(deftest game-over-test
  (testing "a lost game says so, under the score"
    (is (= (str "┌────┐\n"
                "│    │\n"
                "└────┘\n"
                "score 30\n"
                "game over\n")
           (r/render (mk {:w 2 :h 1 :score 30 :game-over true})))))

  (testing "a live game does not"
    (is (not (str/includes? (r/render (mk {})) "game over")))))

(deftest real-game-test
  (testing "a real world renders a box of the right size"
    (let [lines (str/split-lines (r/render (c/new-world {:w 20 :h 12})))]
      (is (= 14 (count (remove #(str/starts-with? % "score") lines))))
      (is (every? #(= 42 (count %)) (take 14 lines))))))

(deftest cells-test
  (let [by-glyph (fn [world] (into {} (map (juxt :text identity)) (r/cells world)))]

    (testing "each piece carries its own color"
      (let [cells (by-glyph (mk {:w 3 :h 2 :head [1 0] :segments [[0 0]] :food [2 1]}))]
        (is (= :cyan  (:fg (cells "██"))))
        (is (= :green (:fg (cells "▓▓"))))
        (is (= :red   (:fg (cells "◆◆"))))))

    (testing "a piece sits at twice its x, one in from the frame"
      (let [head (get (by-glyph (mk {:w 5 :h 3 :head [3 2]})) "██")]
        (is (= 7 (:col head)))
        (is (= 3 (:row head))))))

  (testing "the head is dropped once it crashes off the grid"
    (let [texts #(set (map :text (r/cells %)))]
      (is (contains? (texts (mk {:w 3 :h 2 :head [2 1]})) "██"))
      (is (not (contains? (texts (mk {:w 3 :h 2 :head [3 1]})) "██")))
      (is (not (contains? (texts (mk {:w 3 :h 2 :head [1 2]})) "██")))))

  (testing "painting the cells is what render returns"
    (let [w (mk {:w 4 :h 3 :head [1 1] :segments [[0 1]] :food [3 0] :score 40})]
      (is (= (r/render w) (r/paint (r/cells w)))))))

(deftest blanks-cover-the-board-test
  ;; the screen only redraws cells that changed, so anything not covered
  ;; every frame keeps whatever was drawn there last frame
  (let [world (mk {:w 4 :h 3 :head [1 1] :segments [[0 1]] :food [3 0]})
        cells (r/cells world)
        blanks (filter #(str/blank? (:text %)) cells)]

    (testing "one blank run per row, spanning the whole interior"
      (is (= 3 (count blanks)))
      (is (= #{1} (set (map :col blanks))))
      (is (= #{1 2 3} (set (map :row blanks))))
      (is (every? #(= 8 (count (:text %))) blanks)))

    (testing "blanks are laid down before the pieces, so pieces win"
      (let [order (map :text cells)]
        (is (< (.indexOf (vec order) (str/join (repeat 4 r/blank)))
               (.indexOf (vec order) "██")))))))

(deftest hole-test
  (testing "a hole is drawn in its own color"
    (let [cell (first (filter #(= "◎◎" (:text %)) (r/cells (mk {:hole [2 1]}))))]
      (is (= :magenta (:fg cell)))
      (is (= [5 2] [(:col cell) (:row cell)]))))

  (testing "the head is drawn over the hole it is standing in"
    (is (= (str "┌────┐\n"
                "│██  │\n"
                "└────┘\n"
                "score 0\n")
           (r/render (mk {:w 2 :h 1 :head [0 0] :hole [0 0]})))))

  (testing "a board with no hole draws none"
    (is (not (str/includes? (r/render (mk {})) "◎◎")))))

(deftest bad-fruit-test
  (testing "bad fruit is a hollow diamond, and its own color"
    (let [cell (first (filter #(= "◇◇" (:text %)) (r/cells (mk {:bad [0 1]}))))]
      (is (= :yellow (:fg cell)))
      (is (= [1 2] [(:col cell) (:row cell)]))))

  (testing "it reads apart from the good food beside it"
    (is (= (str "┌────┐\n"
                "│◆◆◇◇│\n"
                "└────┘\n"
                "score 0\n")
           (r/render (mk {:w 2 :h 1 :food [0 0] :bad [1 0]})))))

  (testing "a board with no bad fruit draws none"
    (is (not (str/includes? (r/render (mk {})) "◇◇")))))
