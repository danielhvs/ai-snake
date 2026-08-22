(ns game.input
  "What a keypress means.

  Lanterna hands us either a keyword for a special key (`:left`,
  `:escape`) or a `Character` for anything typed, so there are no raw
  bytes and no `stty` left to deal with. Both functions here are pure.")

(def ^:private moves
  {:up    :up   :down :down :left :left :right :right
   \w     :up   \a    :left \s    :down \d     :right
   \k     :up   \h    :left \j    :down \l     :right})

(def ^:private quits
  #{\q \Q :escape})

(defn action
  "The move a key means, or `:quit`, or nil for a key we ignore."
  [key]
  (cond
    (nil? key)   nil
    (quits key)  :quit
    :else        (moves key)))

(defn resolve-keys
  "Fold everything typed since the last frame into one action.

  Bursts happen: hold a key down and several presses land between two
  frames. Quitting anywhere in the burst beats every direction in it,
  and otherwise the last direction wins. Keys we ignore leave the
  pending move alone."
  [keys]
  (reduce (fn [chosen key]
            (let [a (action key)]
              (cond
                (= :quit chosen) :quit
                (= :quit a)      :quit
                (nil? a)         chosen
                :else            a)))
          nil
          keys))
