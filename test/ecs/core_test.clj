(ns ecs.core-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.java.io :as io]
            [ecs.core :as ecs]))

(deftest create-world-test
  (testing "a fresh world is empty and has an id counter"
    (is (= {:next-id 0 :entities #{} :components {} :systems []}
           (ecs/create-world)))))

(deftest spawn-test
  (testing "spawn returns the new world and the new id"
    (let [[w id] (ecs/spawn (ecs/create-world))]
      (is (= 0 id))
      (is (= #{0} (:entities w)))
      (is (= 1 (:next-id w)))))

  (testing "ids are never reused, even after despawn"
    (let [[w a] (ecs/spawn (ecs/create-world))
          w     (ecs/despawn w a)
          [w b] (ecs/spawn w)]
      (is (= 0 a))
      (is (= 1 b))
      (is (= #{1} (:entities w)))))

  (testing "spawn accepts a map of components"
    (let [[w id] (ecs/spawn (ecs/create-world) {:position {:x 1 :y 2}
                                                :glyph   \#})]
      (is (= {:x 1 :y 2} (ecs/get-component w id :position)))
      (is (= \# (ecs/get-component w id :glyph))))))

(deftest component-test
  (let [[w id] (ecs/spawn (ecs/create-world))]

    (testing "add then get"
      (let [w (ecs/add-component w id :position {:x 3 :y 4})]
        (is (= {:x 3 :y 4} (ecs/get-component w id :position)))))

    (testing "get of a missing component is nil"
      (is (nil? (ecs/get-component w id :position))))

    (testing "add overwrites"
      (let [w (-> w
                  (ecs/add-component id :position {:x 1 :y 1})
                  (ecs/add-component id :position {:x 9 :y 9}))]
        (is (= {:x 9 :y 9} (ecs/get-component w id :position)))))

    (testing "remove-component drops only that component"
      (let [w (-> w
                  (ecs/add-component id :position {:x 1 :y 1})
                  (ecs/add-component id :glyph \@)
                  (ecs/remove-component id :position))]
        (is (nil? (ecs/get-component w id :position)))
        (is (= \@ (ecs/get-component w id :glyph)))))

    (testing "components are stored by type first, for O(1) type lookup"
      (let [w (ecs/add-component w id :position {:x 1 :y 1})]
        (is (= {:position {id {:x 1 :y 1}}} (:components w)))))))

(deftest components-of-test
  (testing "every component of one entity, as a map"
    (let [[w id] (ecs/spawn (ecs/create-world) {:position {:x 1 :y 2} :glyph \#})]
      (is (= {:position {:x 1 :y 2} :glyph \#} (ecs/components-of w id)))))

  (testing "an entity with no components has none"
    (let [[w id] (ecs/spawn (ecs/create-world))]
      (is (= {} (ecs/components-of w id))))))

(deftest despawn-test
  (testing "despawn removes the entity and all of its components"
    (let [[w a] (ecs/spawn (ecs/create-world) {:position {:x 1 :y 1} :glyph \a})
          [w b] (ecs/spawn w {:position {:x 2 :y 2}})
          w     (ecs/despawn w a)]
      (is (= #{b} (:entities w)))
      (is (nil? (ecs/get-component w a :position)))
      (is (nil? (ecs/get-component w a :glyph)))
      (is (= {:x 2 :y 2} (ecs/get-component w b :position)))))

  (testing "despawning an unknown entity is a no-op"
    (let [w (ecs/create-world)]
      (is (= w (ecs/despawn w 42))))))

(deftest entities-with-test
  (let [[w a] (ecs/spawn (ecs/create-world) {:position {:x 1 :y 1} :glyph \a})
        [w b] (ecs/spawn w {:position {:x 2 :y 2}})
        [w c] (ecs/spawn w {:glyph \c})]

    (testing "one component type"
      (is (= #{a b} (ecs/entities-with w :position)))
      (is (= #{a c} (ecs/entities-with w :glyph))))

    (testing "several types intersect"
      (is (= #{a} (ecs/entities-with w :position :glyph))))

    (testing "an unknown component type matches nothing"
      (is (= #{} (ecs/entities-with w :velocity)))
      (is (= #{} (ecs/entities-with w :position :velocity))))))

(deftest systems-test
  (testing "tick runs systems in order and hands each one dt"
    (let [record (fn [tag] (fn [w dt] (update w :log (fnil conj []) [tag dt])))
          w      (-> (ecs/create-world)
                     (ecs/add-system (record :first))
                     (ecs/add-system (record :second))
                     (ecs/tick 0.5))]
      (is (= [[:first 0.5] [:second 0.5]] (:log w)))))

  (testing "each system sees the world the previous one returned"
    (let [bump (fn [w _dt] (update w :n (fnil inc 0)))
          w    (-> (ecs/create-world)
                   (ecs/add-system bump)
                   (ecs/add-system bump)
                   (ecs/tick 1))]
      (is (= 2 (:n w)))))

  (testing "a world with no systems is unchanged"
    (let [w (ecs/create-world)]
      (is (= w (ecs/tick w 1))))))

(deftest library-knows-nothing-about-the-game-test
  (testing "no ecs namespace requires a game namespace"
    (doseq [f    (->> (file-seq (io/file "src/ecs"))
                      (filter #(.endsWith (.getName %) ".clj")))
            :let [src (slurp f)]]
      (is (not (re-find #"\bgame\." src))
          (str (.getPath f) " must not reference the game")))))
