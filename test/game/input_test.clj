(ns game.input-test
  (:require [clojure.test :refer [deftest is testing]]
            [game.input :as input]))

(deftest arrow-keys-test
  (testing "Lanterna's arrow keywords are directions"
    (is (= :up    (input/action :up)))
    (is (= :down  (input/action :down)))
    (is (= :left  (input/action :left)))
    (is (= :right (input/action :right)))))

(deftest letter-keys-test
  (testing "wasd works too"
    (is (= :up    (input/action \w)))
    (is (= :left  (input/action \a)))
    (is (= :down  (input/action \s)))
    (is (= :right (input/action \d))))

  (testing "so do the vim keys"
    (is (= :up    (input/action \k)))
    (is (= :down  (input/action \j)))
    (is (= :left  (input/action \h)))
    (is (= :right (input/action \l)))))

(deftest quitting-test
  (testing "q and escape quit"
    (is (= :quit (input/action \q)))
    (is (= :quit (input/action \Q)))
    (is (= :quit (input/action :escape)))))

(deftest ignored-keys-test
  (testing "anything else means nothing"
    (is (nil? (input/action \z)))
    (is (nil? (input/action \space)))
    (is (nil? (input/action :enter)))
    (is (nil? (input/action nil)))))

(deftest resolve-keys-test
  (testing "no keys, no action"
    (is (nil? (input/resolve-keys [])))
    (is (nil? (input/resolve-keys nil))))

  (testing "one key is its own action"
    (is (= :left (input/resolve-keys [:left]))))

  (testing "when several arrive at once the last direction wins"
    (is (= :down (input/resolve-keys [:up :down])))
    (is (= :right (input/resolve-keys [\w \a \d]))))

  (testing "quitting beats anything typed in the same burst"
    (is (= :quit (input/resolve-keys [:up \q :down])))
    (is (= :quit (input/resolve-keys [\q]))))

  (testing "keys we ignore do not clear the last move"
    (is (= :up (input/resolve-keys [:up \z :enter])))
    (is (nil? (input/resolve-keys [\z \z])))))
