# Arena Spotlight quality corpus

Regenerates `app/src/test/resources/arena_spotlight_corpus.jsonl`, the JS verdicts that
`ArenaSpotlightQualityTest` checks `ArenaSpotlightQuality` against. Rerun it whenever
actifit-bot's `arena_spotlight.js` qualityCheck changes, port the change to Java and run the tests.

1. `quality.mjs`: the quality-check section of the website's `utils/arenaSpotlight.js` (a copy
   of the bot's), from `export const SPOTLIGHT_QUALITY` up to (not including) `export const spotlightBody`.
2. `python strings.py ../../app/src/main/res strings.json`: every app string, every locale.
3. `python fetch.py replies.json`: real public replies under recent ecency.waves / peak.snaps posts.
4. `node gen.mjs strings.json replies.json corpus_full.jsonl corpus_small.jsonl`: writes the
   verdicts. The full file (about 75k cases) is for a one-off parity run; commit a sample
   (the committed one keeps all spec cases, 2.5% of the prefill cases and 6% of the rest).

Generated files (`quality.mjs`, `*.json`, `*.jsonl`) are not committed here.
