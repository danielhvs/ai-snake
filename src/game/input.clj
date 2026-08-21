(ns game.input
  "Reading the keyboard without a library.

  `decode` is the pure half: bytes in, a keyword out. The rest talks to
  the terminal, which needs `stty raw` so keys arrive the moment they
  are pressed instead of waiting for Enter."
  (:require [clojure.string :as str]))

(def ^:private arrows
  "The tail of an escape sequence: ESC [ A and friends."
  {(int \A) :up (int \B) :down (int \C) :right (int \D) :left})

(def ^:private letters
  (into {} (for [[k v] {\w :up \a :left \s :down \d :right
                        \k :up \h :left \j :down \l :right}]
             [(int k) v])))

(def ^:private quit-keys
  "q, and ctrl-c, which raw mode hands us as a byte instead of a signal."
  #{(int \q) (int \Q) 3})

(defn decode
  "The move meant by a burst of bytes, or `:quit`, or nil.

  Bursts happen: hold a key down and several presses land between two
  frames. The last direction wins, and a quit anywhere in the burst
  beats every direction in it."
  [codes]
  (loop [[c & more :as all] (seq codes)
         move               nil]
    (cond
      (nil? all)       move
      (quit-keys c)    :quit
      (= 27 c)         (let [[bracket letter & rest] more]
                         (if (= 91 bracket)
                           (recur rest (or (arrows letter) move))
                           (recur more move)))
      :else            (recur more (or (letters c) move)))))

(defn- stty
  "Terminal settings have to be changed through the tty itself, not
  through this process's stdin, which the JVM has already taken."
  [& args]
  (-> (ProcessBuilder. ["sh" "-c" (str "stty " (str/join " " args) " < /dev/tty")])
      (.inheritIO)
      (.start)
      (.waitFor)))

(defn raw-mode!
  "Keys arrive one at a time and are not echoed back at the player."
  []
  (stty "raw" "-echo"))

(defn cooked-mode!
  "Put the terminal back the way we found it."
  []
  (stty "sane"))

(defn poll
  "Whatever has been typed since the last frame, without blocking."
  []
  (let [waiting (.available System/in)]
    (when (pos? waiting)
      (decode (vec (repeatedly waiting #(.read System/in)))))))
