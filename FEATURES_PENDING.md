# Pending work (collected from the requests so far, 2026-12-04)

This file lists what was requested but is NOT finished yet. Finished items are in the feature files
(FEATURES_1_x.md) and in the git history. Planned features for 1.5 are in FEATURES_1_5.md.

Rules that still apply: shared code in `common/`, English code and docs, en_us + es_es + ja_jp lang keys for every
new text, configs with `_help` + sanitize. Build with `./gradlew :neoforge:build` after each step.

## A. Remove features (the game becomes: shop management + TCG battles + card trading with Pokémon)

Keep: shop management (buy, stock, sell, staff: cashier, guard), money, cards, packs, binders, the TCG duels, the
TCG league (usable as it is), and the Pokémon-card trade with the Trader.

### A1. Customers and NPCs to remove
- Beggar (`entity/BeggarEntity`)
- Black market (`entity/BlackMarketEntity`, black market achievement `black_market`)
- Mayor (`entity/MayorEntity`)
- Rival taunter (`entity/RivalTaunterEntity`)
- Cleaning: janitor (`entity/JanitorEntity`, `shop/JanitorUpgrades`), cleanliness (`shop/Cleanliness`, `CleanConfig`),
  smell, droppings, graffiti, cleaning items and the cleaning robot
- Troubles (incidents): `events/incident/` (puddle, debris, dirt, droppings, scorch, sparks, mess, package)

### A2. Other systems to remove
- Ranking app (`phone/Ranking.java`, the phone app, Don-rivalry `lategame/rivalry/DonRivalry` if it depends on it)
- Campaigns: `lategame/marketing/` and the campaign part of `lategame/peak/ShopPeak` (ShopLife calls `ShopPeak`
  for arrivals and the thief weight: split the file first, then remove the campaign part only)
- Daily events: keep the 35 listed events (done). The "daily rumor" (`ShopLife` buzz, -5 to +5 reputation each day):
  decide whether to remove it.
- `lategame/` (206 files): remove everything except what the shop, the money and the TCG battles need. Do this in
  stages, each stage built and committed on its own, because `ShopLife`, `ShopPeak`, `CompeteHub`, `LifeHub`
  and `EventManager` call into it.

### A3. Remove the achievement toasts (old vanilla advancement system)
- The achievement definitions (data/tcgshop/advancement) are already removed.
- Still to remove: `mixin/PlayerAdvancementTrackerMixin`, `mixin/client/ToastManagerMixin`,
  `mixin/client/AdvancementToastAccessor`, `client/render/RichAdvancementToast`, the `announceAllAdvancements`
  option, and their entries in the mixin config file.
- `advancement/FunFacts`: decide whether it is still used.
- The masterball-api repository (separate) may have its own card advancements. Check it and remove them too.

## B. Fixed customers (the 10 unique customers): new names, not applied yet

Keep the 10 customers; change their names to these (the first name of each pair):

| # | Name | Type |
|---|---|---|
| 0 | オーキド・ゴージャス | WHALE |
| 1 | カゲロウ | THIEF |
| 2 | キクばあちゃん | REGULAR |
| 3 | たんパンのケンタ | REGULAR |
| 4 | シズ博士 | PICKY |
| 5 | クサナギ | PICKY |
| 6 | チャド | HAGGLER |
| 7 | ルナ | REGULAR |
| 8 | ゲンジ | TRADER |
| 9 | マダム・カトレア | SELLER |

Places to change: `entity/FixedCustomers.java` (name field and comment), `entity/NpcIdentity.java` (name list and
comment), and the dialogue lines in en_us, es_es and ja_jp (they contain the old names). Decide how the dialogue
language is handled first: Japanese names in English and Spanish text, or a rewrite of those lines.

## C. Achievements as messages (done, to check)
- Done: achievements are delivered as phone messages (subject = name, body = description, reward when opened).
- To check in game: the subject and reward lines in the message app; the reward is paid once.
- Decide: the reward amount (default 1,000円, config `achievementReward`).
- Title and species achievements (`Titles.java`) can produce many messages at once. Decide whether to batch them.
- The `black_market` achievement has no name key in the language files (it goes away with A1).

## D. Customer arrival system (asked, not decided)
- Current logic is explained in the chat (spawn check every 5 s, a chance from reputation and many multipliers,
  capacity and queue, the customer type weights). The owner (or a partner, or the general manager) must be within
  96 blocks of the shop core.
- Change wanted, not decided. Ask what to change before editing.

## E. 1.5 features (see FEATURES_1_5.md)
- Casino slot ceiling flicker (z-fighting)
- Saved decks (unlimited, file per player, dropdown / scroll list)
- Ownership check per deck (2 copies in a deck need 2 owned; decks do not share the owned count)
- "Cannot be used in duels" marker on cards without an engine mapping
- Direct placement from the General Binder into empty showcases and displays
- Mapping of the remaining cards to the duel engine (data work)

## F. Items to verify (done in code, not yet tested in game)
- Thief chance and take chance (ShopLife, ThiefTiers, CustomerEntity, EconomyConfig `thief*`)
- Card prices: generation multiplier and rarity multipliers (the 7 special rarities use the target values)
- Money shown in 円 with comma grouping (`PriceService.format`), card picker shows whole numbers
- Event list (35 kept) and the Japanese language file
- Achievements as messages
- Note: the `FurnitureApp.compact` short form (1.2M-style) is still used when the full price does not fit a tile. Ask
  whether to remove it.

## G. Build and release
- Build order: `masterball-api` (`gradlew.bat build` or `:common:build :neoforge:build`), then `cd-main`
  (`gradlew.bat :neoforge:build`). Gradle caches may need `gradlew.bat --stop` and deleting
  `%USERPROFILE%\.gradle\caches\fabric-loom` if a build is interrupted.
