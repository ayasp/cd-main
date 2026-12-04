# 1.5 — planned features (requested 2026-12-04)

Base: current `main`. Same project rules as before: shared code in `common/`, loader hooks only through the
masterball-api platform layer, English code and docs, en_us + es_es + ja_jp lang keys for every new text, configs with
`_help` + sanitize. Build with `./gradlew :neoforge:build` (and `:fabric:build` if used).

Decisions already taken:
- The TCG League stays as it is (it is usable now). No change to the league.
- Saved decks: no limit on the number of decks.
- Cards without an engine mapping are not playable in duels.

## 1. Casino slot machine: flickering ceiling
- Red and white flicker on the slot machine's ceiling: two faces are at the same position (z-fighting).
- Fix the geometry of the slot machine model so the faces are not coplanar (offset one face or remove the hidden one).
- Check the other casino machines for the same problem.

## 2. Place cards straight from the General Binder
- Holding a General Binder and right-clicking an empty showcase or display slot (any shelf that sells or displays
  cards) places a card from the binder into that slot.
- The card to place is chosen in a small picker (the existing card picker is reused where possible).
- Reuse the existing "place a card by hand" logic, so the rules for slots, prices and stock stay the same.
- Holding a single card and right-clicking still works as before.

## 3. Saved decks
- A player can save any number of decks. No limit.
- Decks are stored in a file, one file per player, in the world data folder (e.g. `tcgshop_decks/<player-uuid>.json`).
  Each deck has a name and a list of cards (card id and count). Writes are done safely (write a temp file, then move).
- The duel setup (friendly duel, house duel, play table) selects a deck from a **dropdown / scrollable list**
  of the player's decks.
- Create, rename, copy and delete decks in the deck builder.

## 4. Cards without an engine mapping
- Some cards have an image but no mapping to the duel engine. These cards are still shown in binders and shops.
- On such a card (in the binder, the card zoom and the tooltip) a clear text is shown on the card:
  "対戦で使用できません" / "Cannot be used in duels" / "No se puede usar en duelos".
- Such cards cannot be added to a deck. A deck that contains one is shown with a warning.
- The mapping work (matching engine card numbers with card-library numbers and names, `tools/gen_ptcg_map.py`) is
  a separate data task. Cards that are mapped later become usable without any code change.

## 5. Duels only with owned cards
- Every card in a deck must be owned by the player (in a General Binder or a Personal Binder they carry) to use the
  deck in a duel.
- Before a duel starts, the deck is checked. Missing cards are listed for the player; the duel is not started.
- The check is per deck: for each card, the number of copies in that deck must be less than or equal to the number
  the player owns. Decks do not share the owned count.
  Example: two decks that each contain 2 copies of the same card. Owning 2 copies is OK for each deck (both decks
  are valid). Owning 1 copy is not OK (both decks are invalid for that card).

## Work order
1. Casino slot ceiling (small, visual)
2. Saved decks (file storage, deck builder, selection list)
3. Duel ownership check (uses the decks from step 2)
4. Unmapped-card marker (binder, zoom, tooltip, deck builder)
5. Direct placement from the General Binder
6. Mapping work for the cards that are not mapped yet (data)

## Decisions
- Ownership is checked per deck (see section 5). Decks do not share the owned count.

## Open points
- None for now. Ask before adding anything not listed here.
