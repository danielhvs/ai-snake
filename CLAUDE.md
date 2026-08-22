# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

Two things in one repo:

1. `ecs.core` - a small Entity Component System library, written from
   scratch, no dependencies.
2. `game.*` - a snake game built on top of that library, drawn in the
   terminal with Lanterna.

The point of the project is to build things from scratch for
learning. Prefer hand-written solutions over pulling in libraries
unless there is a clear reason. Lanterna is the one deliberate
exception: it owns raw mode, key decoding and screen buffering, which
were hand-rolled with `stty` and ANSI escapes before.

## Tooling

- Build tool: **Clojure CLI with `deps.edn`** (not Leiningen).
- JDK 21, Clojure 1.12.
- One runtime dependency: `babashka/clojure-lanterna` (the maintained
  fork, wrapping Lanterna 3).
- Run the game: `clojure -M:run`
- Run tests: `clojure -M:test` (cognitect test-runner; files live in
  `test/` and are named `*_test.clj`).

## Layout

```
src/ecs/core.clj          ;; the ECS library
src/game/components.clj   ;; component constructors
src/game/systems.clj      ;; pure world -> world game rules
src/game/render.clj       ;; pure world -> colored cells
src/game/input.clj        ;; pure Lanterna keypress -> action
src/game/main.clj         ;; the loop, the only impure namespace
```

## The boundary

`ecs.*` must never require `game.*`. The library knows nothing about
snakes, grids, or rendering. A test asserts this.

## ECS conventions

The world is a plain immutable map:

```clojure
{:next-id 0 :entities #{} :components {} :systems []}
```

- Components live at `{:components {ckey {entity-id data}}}` so
  component-type lookup is O(1) on the outer map.
- A **system** is a function `(fn [world dt] -> world)`. Systems are
  pure: they take a world and return a new one. Do not mutate.
- Use `ecs/entities-with` to find entities instead of walking
  `:entities` by hand.
- Add new primitives to `ecs.core` rather than reaching into the world
  map from game code.

## Rendering and randomness

- `game.render/cells` is the single source of truth: a pure function
  from world to a vector of `{:col :row :text :fg}`, in painting order,
  so later cells cover earlier ones. `render` paints those onto a blank
  canvas and returns a string, which keeps exact-string assertions
  available in tests and makes worlds readable at the REPL.
- `game.input` never touches the terminal. Lanterna hands `game.main` a
  keyword or a character; `action` and `resolve-keys` turn that into a
  move, and both are pure.
- Randomness (food placement) is a seeded value carried in the world,
  never a bare call to `rand-int`, so systems stay testable.

## Style

- TDD: write the failing test first.
- Standard Clojure style: kebab-case, docstrings on public defs,
  `:require` with `:as` aliases.
