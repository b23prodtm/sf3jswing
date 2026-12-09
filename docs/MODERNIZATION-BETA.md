# Modernization beta — kernel and API

Incremental Java 8 step. No FIFO rewrite, no microservice split, no public
behavior change for existing `ThreadWorks.doLater` / `doAndWait` callers.

## 1. Inventory

| Module | Role | Current tree |
|---|---|---|
| `sf3jswing-jxakernel-1.4.0` | kernel: threads, IO, resources, UI shell | active |
| `sf3jswing-jigaxtended-4.7.0` | sf3jswing-API: sprites, rendering, editors | active |
| `sf3jswing-thegame-ant-0.10.0` | THEGAME, uses `ModelAnimBrowser` | consumer |
| `sf3jswing-imcbrowser-2.6.0` | IMC Browser | consumer |
| `sf3jswing-imagemulticonverter-ant-2.4.0` | ImageMultiConverter | consumer |
| `*-1.3.5` / `*-4.6.7` | archived copies | do not edit |

```text
THEGAME / AnimsBrowser          IMC Browser / ImageMultiConverter
        |                                  |
        v                                  v
 ModelAnimBrowser.runOffEdt          BackgroundWork.call
        \                                  /
         v                                v
              jigaxtended BackgroundWork
                         |
                         v
              jxakernel WorkScheduler
              jxakernel ThreadWorks  (FIFO, unchanged)
                         |
                         v
                    Swing EDT wrappers
```

Subdomains stay in-process: kernel-core (`ThreadWorks`, `WorkScheduler`),
kernel-image (API `ImageCollection` / `Sprite`), kernel-events (input models),
kernel-resource (`FileHelper`, extensions), kernel-game (rendering scene),
kernel-network (game `PortMapping` / remote players), kernel-persistence
(settings, SQL). Cross-calls stay as they are. No new module boundary.

## 2. Concurrency

| Site | Role | Risk | Java 8 proposal |
|---|---|---|---|
| `ThreadWorks` Timer + thread-per-task + `wait` | FIFO works, security dispatcher | HIGH (thread explosion, no timeout, EDT if caller waits) | Keep. Opt-in `callDetached` |
| `WorkScheduler` | bounded daemon pool, timeout, `CompletableFuture` | LOW if callers do not nest waits | This beta |
| `StatusPane.cancelAll` | interrupt loops on synchronized maps | MEDIUM (spin on `SecurityException`) | Later, do not touch UI exit path |
| `InteractiveModel.runValidate` | `new Thread` + `join` | HIGH on the caller | Later, not this beta |
| `ImageCollection` loaders | two FIFO `ThreadWorks` + `wait` | MEDIUM | Unchanged |
| Swing `invokeLater` / `invokeAndWait` | EDT hop used by game and IMC | LOW if callers stay off the EDT | Keep `ThreadWorks.Swing` |

No deadlock was proven. The fixed pool can deadlock if `callAndWait` is nested
on the same scheduler. Do not do that.

## 3. Swing

UI stays above services. New work goes UI -> `BackgroundWork` / `runOffEdt` ->
`WorkScheduler`, never onto the EDT. Existing listeners and models are
untouched. `invokeAndWait` from the EDT still throws, as before.

## 4. Modularisation

Light hexagonal port, not a new build:

- driving side: Swing tools (`ModelAnimBrowser`, IMC, game dialogs)
- port: `BackgroundWork`, `ThreadWorks.callDetached`
- driven side: `WorkScheduler`

Do not extract jars in this beta. Archived 4.6.7 / 1.3.5 stay frozen.

## 5. Microservices

Refuse. Image conversion, animation browse, and the match loop are in-process
and share heap images. A process split would copy frames and break the editor.
Modular monolith first. A local library split is the only later option worth
scoring, and not in this PR.

## 6. Java 8

Applied: `ExecutorService`, timeout `Future.get`, `CompletableFuture` on the
new type only. Not applied: mass lambdas, `java.time`, streams. Those do not
pay for themselves in the FIFO dispatcher.

## 7. Performance

| Item | Class | This beta |
|---|---|---|
| Thread-per-task in `ThreadWorks` | HIGH | avoided on the opt-in path (pool capped at 4) |
| Nested `callAndWait` | HIGH if misused | documented, tested only for non-nested use |
| Image copies, caches | MEDIUM | not touched |
| Extra `Timer` in unchanged FIFO | LOW for this PR | left in place |

## 8. Backlog

| Phase | Task | Effort | Risk | Priority | Depends on |
|---|---|---|---|---|---|
| 0 | Keep unsigned `ant build-jar` red/green honest | S | HIGH | P0 | CI |
| 1 | Headless test for `callDetached` inside the kernel jar | M | MEDIUM | P1 | this beta |
| 2 | Stay on Java 8 language level for new kernel code | S | LOW | P0 | this beta |
| 3 | Move one non-FIFO loader to `callDetached` after a profile | M | HIGH | P2 | phase 1 |
| 4 | In-process services only (`BackgroundWork`) | S | LOW | P1 | this beta |
| 5 | No cloud split | — | — | — | refuse until protocol bounds exist |

Network `ObjectInputStream` remains critical and out of this beta.

## 9. ThreadWorks

ANALYSE — FIFO `Timer` plus one `Thread` per task. Game and IMC depend on that
order. No timeout on `doAndWait`.

RISQUES — Rewriting the queue can reorder image loads and menu commands.
Adding a method does not.

DECISION — Add `WorkScheduler` beside the queue. `cancelAllSchedules` also
interrupts the detached pool when one was created. Otherwise the method is
unchanged.

CODE — `WorkScheduler`, `ThreadWorks.callDetached` / `submitDetached`,
`BackgroundWork`, `ModelAnimBrowser.runOffEdt`.

TESTS — `WorkSchedulerTest` (JUnit 4, headless, no Swing).

COMMIT — `feat(kernel): add opt-in Java 8 work scheduler`
