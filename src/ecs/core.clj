(ns ecs.core
  "A small Entity Component System.

  The world is a plain immutable map:

      {:next-id 0 :entities #{} :components {} :systems []}

  An *entity* is just a long. A *component* is arbitrary data filed
  under a keyword. A *system* is a function `(fn [world dt] -> world)`.

  Components are stored type-first, `{ckey {entity-id data}}`, so
  finding every entity of a given component type is one map lookup."
  (:require [clojure.set :as set]))

(defn create-world
  "An empty world."
  []
  {:next-id 0 :entities #{} :components {} :systems []})

(defn add-component
  "Attach `data` to `id` under `ckey`, replacing anything already there."
  [world id ckey data]
  (assoc-in world [:components ckey id] data))

(defn- prune
  "Drop a component type once its last entity is gone, so an empty world
  stays equal to a fresh one."
  [world ckey]
  (cond-> world
    (empty? (get-in world [:components ckey])) (update :components dissoc ckey)))

(defn remove-component
  "Detach `ckey` from `id`. Other components of `id` are untouched."
  [world id ckey]
  (-> world
      (update-in [:components ckey] dissoc id)
      (prune ckey)))

(defn get-component
  "The data filed under `ckey` for `id`, or nil."
  [world id ckey]
  (get-in world [:components ckey id]))

(defn components-of
  "Every component of `id`, as a `{ckey data}` map."
  [world id]
  (reduce-kv (fn [acc ckey by-entity]
               (if-some [data (find by-entity id)]
                 (assoc acc ckey (val data))
                 acc))
             {}
             (:components world)))

(defn spawn
  "Create an entity, optionally with a `{ckey data}` map of components.
  Returns `[world id]`. Ids are handed out once and never reused."
  ([world] (spawn world nil))
  ([world components]
   (let [id (:next-id world)]
     [(-> (reduce-kv #(add-component %1 id %2 %3) world components)
          (update :entities conj id)
          (assoc :next-id (inc id)))
      id])))

(defn despawn
  "Remove `id` and every component attached to it."
  [world id]
  (reduce (fn [w ckey] (remove-component w id ckey))
          (update world :entities disj id)
          (keys (:components world))))

(defn entities-with
  "The set of entities carrying every one of `ckeys`."
  [world ckey & ckeys]
  (transduce (map #(-> world :components (get %) keys set))
             (completing set/intersection)
             (-> world :components (get ckey) keys set)
             ckeys))

(defn add-system
  "Append `f`, a `(fn [world dt] -> world)`, to the system pipeline."
  [world f]
  (update world :systems conj f))

(defn tick
  "Advance the world by `dt`, threading it through every system in the
  order they were added."
  [world dt]
  (reduce (fn [w system] (system w dt)) world (:systems world)))
