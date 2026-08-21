(ns game.input-test
  (:require [clojure.test :refer [deftest is testing]]
            [game.input :as input]))

(def ^:private esc 27)
(def ^:private bracket 91)

(defn- arrow [letter] [esc bracket (int letter)])

(deftest arrow-keys-test
  (testing "the four arrow keys, each three bytes long"
    (is (= :up    (input/decode (arrow \A))))
    (is (= :down  (input/decode (arrow \B))))
    (is (= :right (input/decode (arrow \C))))
    (is (= :left  (input/decode (arrow \D))))))

(deftest letter-keys-test
  (testing "wasd works too"
    (is (= :up    (input/decode [(int \w)])))
    (is (= :left  (input/decode [(int \a)])))
    (is (= :down  (input/decode [(int \s)])))
    (is (= :right (input/decode [(int \d)]))))

  (testing "so do the vim keys"
    (is (= :up    (input/decode [(int \k)])))
    (is (= :down  (input/decode [(int \j)])))))

(deftest quitting-test
  (testing "q quits"
    (is (= :quit (input/decode [(int \q)]))))

  (testing "ctrl-c quits, since raw mode swallows the signal"
    (is (= :quit (input/decode [3]))))

  (testing "quitting beats anything typed in the same burst"
    (is (= :quit (input/decode (concat (arrow \A) [(int \q)] (arrow \B)))))))

(deftest burst-test
  (testing "when several keys arrive at once the last one wins"
    (is (= :down (input/decode (concat (arrow \A) (arrow \B)))))
    (is (= :left (input/decode [(int \w) (int \a)]))))

  (testing "keys we do not use are ignored, they do not clear the last move"
    (is (= :up (input/decode (concat (arrow \A) [(int \z) 9 32]))))
    (is (nil? (input/decode [(int \z)])))
    (is (nil? (input/decode [])))
    (is (nil? (input/decode nil))))

  (testing "a lone escape is not a direction"
    (is (nil? (input/decode [esc])))
    (is (nil? (input/decode [esc bracket])))))
