# ai-snake

[![test](https://github.com/danielhvs/ai-snake/actions/workflows/test.yml/badge.svg)](https://github.com/danielhvs/ai-snake/actions/workflows/test.yml)

Snake in the terminal, built on an Entity Component System written from
scratch in Clojure.

```
┌────────────────────────────┐
│                            │
│                    ◎◎      │
│                            │
│        ▓▓▓▓▓▓██            │
│  ◆◆    ▓▓                  │
│        ▓▓                  │
│      ◇◇                    │
└────────────────────────────┘
score 70
```

## Play

```
clojure -M:run
```

| key | does |
| --- | --- |
| arrows, `wasd`, `hjkl` | turn |
| `q`, escape | quit |

The board sizes itself to your terminal.

## Rules

| | |
| --- | --- |
| `██` `▓▓` | you |
| `◆◆` | food: 10 points, one cell longer |
| `◇◇` | bad fruit: one cell shorter. Eat it at starting size and you die |
| `◎◎` | hole: teleports you to a random free cell, then closes for 5s |

Walls and your own body are fatal. Holes never drop you onto anything,
so a teleport cannot be what kills you.

## Test

```
clojure -M:test
```

## How it is put together

The world is a plain immutable map:

```clojure
{:next-id 0 :entities #{} :components {} :systems []}
```

An entity is a long. A component is data filed under a keyword, stored
type-first as `{ckey {entity-id data}}` so finding every entity of a
type is one lookup. A system is `(fn [world dt] -> world)` and is pure.
`ecs/tick` threads the world through the pipeline.

The snake is not one entity: the head carries `:snake-head`,
`:position` and `:direction`, and every body cell is its own entity
carrying `:position` and `:segment {:age n}`. Age counts moves since
that cell was the head, so dropping the tail means dropping the oldest
segment.

```
src/ecs/core.clj          the library, no game knowledge, no deps
src/game/components.clj   component constructors, the starting world
src/game/systems.clj      the rules, one pure system each
src/game/render.clj       pure world -> positioned, colored cells
src/game/input.clj        pure keypress -> action
src/game/main.clj         the loop, the only impure namespace
```

Nothing but `main` touches the terminal or the clock. Input arrives as
`:pending-input` on the world and randomness comes from a seed carried
in the world, so every rule is tested by handing it a world and looking
at the one that comes back.

The one dependency is [Lanterna](https://github.com/mabe02/lanterna)
(via `babashka/clojure-lanterna`), which owns raw mode, key decoding
and screen buffering. Everything else is hand-written on purpose.
