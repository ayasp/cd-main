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
- Event list (35 kept) and the Japanese language file
- Achievements as messages
- Note: the `FurnitureApp.compact` short form (1.2M-style) is still used when the full price does not fit a tile. Ask
  whether to remove it.

## H. Added 2026-12-04 (remove these too)

### H1. NPCs and the tax / mayor systems — DONE in code (2026-12-04). Left: lang keys `tcgshop.mayor.*` / `tax*` in en_us, es_es, ja_jp (delete them), and the NpcConfig comment lines.
- Tax office: `npc/TaxOffice`
- Mayor: `entity/MayorEntity`, and `compat/MayorBattle`

### H2. Collector theft: keep the theft, change the consequence
- `entity/CollectorTheft` and `entity/CollectorHunt` (the collector no longer hunts the thief).
- New rule: the thief can still steal from the Wandering Collector. The collector does NOT fight back.
  The thief's reputation drops, and the thief pays a fine of `reputation x 1,000円` (the thief's reputation value
  multiplied by 1,000円). Question before coding: "reputation" means the reputation of the shop the thief stole for,
  or of the thief? (Default if not answered: the shop's reputation.)

### H3. Phone loans and debt
- `phone/Loans.java` (the loan and debt system and its phone app)

### H4. Don Cobbledome rivalry and sabotage
- `rivalry` (`lategame/rivalry`), including `DonRivalry`

### H5. Master Set and Ultimate Challenge: the Seal system
- The "Seal" feature of the master set and the ultimate challenge (`lategame/mastersets`, `lategame/ultimate`:
  remove only the Seal part first, then check if the rest is still needed; see H10)

### H6. Delivery Drones
- Delivery Drones (`lategame/delivery` drone part; check `PokeDelivery` too)

### H7. Staff Academy
- Staff Academy (`lategame/staff`, the academy part; the General Manager is also in `lategame/staff`: decide)

### H8. MasterBall Mansion key
- MasterBall Mansion Key (`luxury/house`, the key item and its use)

### H9. Prestige
- Prestige (business sale and cycle bonus): `lategame/prestige`

### H10. End content: remove the Empire
- Everything related to the Empire: `lategame/empire`, `EmpireConfig`, `EmpireKit`, and the Empire parts of the
  other systems (franchise, auction, park and more if they are part of the Empire: check each).
- Rule: keep only what the shop, the money and the TCG battles need.

### H11. Titles
- Titles (`collection/Titles.java`, the title achievements, the title lang keys). Their achievements (species and
  title messages in C) go with them.

### H12. World generation
- Remove all structures and features from world generation except the village trash can.
- Files: `data/tcgshop/worldgen`, the structure and feature registrations in `world/`, and the chest loot tables
  that come with them (`data/tcgshop/loot_table`), except what the village trash can uses.

### H13. Work order for H
1. Build check after each group (H1 to H12). One group per commit.
2. Start with the groups that have few references: H1, H3, H4, H8, H11.
3. Then H2 (after the question above is answered), H5, H6, H7, H9.
4. Empire and world generation (H10, H12) last, because many systems call into them.

## G. Build and release
- Build order: `masterball-api` (`gradlew.bat build` or `:common:build :neoforge:build`), then `cd-main`
  (`gradlew.bat :neoforge:build`). Gradle caches may need `gradlew.bat --stop` and deleting
  `%USERPROFILE%\.gradle\caches\fabric-loom` if a build is interrupted.


## I. Decisions made 2026-12-04 (apply these)

- **H2 collector theft**: the thief can still steal from the Wandering Collector. The collector does not fight back and
  does not hunt. The fine is paid by the thief: `shop reputation x 1,000円`. Remove `CollectorHunt` first.
- **H8 mansion key**: remove the Mansion key and the mansion house (`luxury/house/`, `MansionService`,
  `MansionState`, `MansionDesign`, the key item, its shop listing and its renderer and screen parts).
- **Statues and halls are removed too** (the Luxury statues in `luxury/`, and the Customer's Hall in
  `lategame/hall/`). Removing the hall also removes its arrival rules from `ShopLife` (the hall
  arrivals: `viaHall`, `hallWaitingCount`, `HALL_WAIT`, and `CustomersHall.arrivalMult`), and the statue
  bonuses in `ShopLife` and `DecorScore`.
- **Titles (H11)**: remove the title feature completely (`collection/Titles`, its display in the binder, the
  player name, the phone and the pack opening, its lang keys and its config).
- **Achievements**: not a gameplay feature any more. They are kept only as phone message texts (subject = name,
  body = description). Remove the achievement reward (`achievementReward`), the claim on open, and the saved
  achievement record (`Achievements` as a SavedData). The message is sent once per achievement; the "once" record
  can stay as a plain set in the save if needed for that.
- **Loans (H3)**, **Don Cobbledome rivalry (H4)**: unchanged from the plan (remove completely).

## J. Removal work order (current plan)
1. Titles (H11) and achievement rewards (I, Achievements)
2. Collector hunt and the new collector theft rule (H2)
3. Mansion key and mansion house (H8), statues and halls (I)
4. Loans (H3), Don rivalry (H4)
5. Seal (H5), delivery drones (H6), staff academy (H7), prestige (H9)
6. Empire (H10), world generation (H12), then the leftover lang keys and items


## K. Decisions 2026-12-04 (later): rewards come through missions

- A completed shop mission (105 missions) arrives as a phone message: subject = mission name, body = the mission's
  hint text, reward = `missionReward` (default 1,000円), paid when the message is opened (once). DONE in code.
- Achievements are sent the same way (`Achievements.sendReward`), with `achievementReward`. The request says the
  achievements with rewards should be merged INTO the missions. NOT DONE yet: the achievement list has to become
  missions (one list, one message type). Until then both kinds exist.
- Vanilla advancement progress and its toasts are removed (mixins and the rich toast). DONE in code.
- Titles: still to remove (see H11). Titles are not part of the new message rule.
- Open question: is `missionReward` one amount for all missions, or a different amount per mission? Default: one amount.


## L. Decisions 2026-12-04 (patch 1)

- **Stolen cards (盗品) are removed as a mechanic.** A stolen card is an ordinary card: it can be sold, stored in
  binders, traded and used like any other card. Remove `CollectorTheft.refuseHot`, `isHot`, `isStolen`, `sayHot`,
  the "hot" checks in `CollectionService`, `BinderServer`, `QuickStore`, `TradeManager`, `ShopDisplayBlock(Entity)`,
  `CardSales`, `TraderScreen`, `CardsKit`, `OwnedCards`, `TcgShopClient` (tooltip), `TraderEntity`.
- **Collector theft (H2)**: the thief can still steal. The collector does not fight back and does not hunt
  (`CollectorHunt` removed, including `TraderEntity.HuntGoal`, the digging, the elytra and `huntEdits`).
  Fine = shop reputation x 1,000円, paid by the thief.
- **Titles (H11)**: removed. NPC names are name only (no species title). Affected: `collection/Titles`,
  `PlayerEntityRendererMixin` (player title label), `TcgNpcRenderer`, `GeneralBinderScreen` (titles list),
  `PhoneScreen`, `BinderServer`, `CollectionService`, `NpcIdentity`, `TcgShop` (species reload and broadcast),
  `PackOpener`, `SealedCases`, `ErrorPacks` (`creditPulls` calls), `ClientCollection.playerTitles`, lang keys.
- Status 2026-12-04: (2) DONE in code: collector hunt AI removed (CollectorHunt deleted, TraderEntity hunt paths removed),
  stealing gives a normal card and the fine (shop reputation x collectorFinePerRep, paid as far as the balance goes, no debt),
  shop reputation loses collectorTheftRepLoss. Left for a cleanup pass: unused `robber` / bossBar fields in TraderEntity,
  the NpcConfig and EconomyConfig collector settings (collectorBreakBlocks, collectorRobbedHealth, collectorHuntVersion...),
  and the lang keys tcgshop.collector_hunt.* / collector_theft.hot / tooltip.
- Status: (1) stolen-card checks REMOVED from all call sites (done). Left: the unused stolen-card methods in
  `entity/CollectorTheft` (refuseHot, isHot, isStolen, sayHot) and the lang key `tcgshop.collector_theft.hot` /
  `.tooltip`: delete with step (2). Next: (2) collector hunt removal and the new fine, (3) titles.


## M. Status 2026-12-04: step 3 (titles) DONE in code
- `collection/Titles` deleted; every call site replaced or removed (player label, NPC role line, binder, phone,
  pack opening credits, set completion, NPC names are name only).
- Left for a cleanup pass (dead, no titles are produced any more): the titles tab in GeneralBinderScreen and the
  titles list in PhoneScreen, `ClientCollection.titles/playerTitles/title`, `TitlesPayload` and the `titles`/`title`
  fields of CollectionSyncPayload / CollectionDeltaPayload, `BinderActionPayload.TITLE_SET`, and the comments that
  still mention Titles (PhoneItem, PhoneScreen, PhoneTier).


## N. Status 2026-12-04: step 4a (loans) DONE in code
- `phone/Loans.java` and `client/phone/LoansApp.java` deleted. Loan guards removed (shops, staff upgrades, grading,
  phone purchases, casino, stock). Stats and Ranking no longer read credit. The phone app grid has no Loans entry.
- Left for a cleanup pass (dead code): `PhoneAppsClient` (loans state, requestLoans, hasLoan, pendingOffer),
  `PhoneScreen` (loanDue, the \"loans\" cases and openApp branch, the loan badge logic), `StatsApp` (credit row),
  `PhoneConfig` loan settings (diamond loan, loanMinTier), `PhoneTier` \"loans\" entry, the loan message kind
  (`KIND_LOAN_OFFER`, MessagesApp offer box), `PhonePayloads` comment, and lang keys `tcgshop.loan.*`,
  `tcgshop.stats.credit`, `tcgshop.casino.loan_blocked`.
- Next: step 4b (Don Cobbledome rivalry, `lategame/rivalry`).


## O. Status 2026-12-04: step 4b (Don Cobbledome rivalry) DONE in code
- `lategame/rivalry` (DonRivalry and its client panel) deleted; registrations in LateGame and EmpireClient removed.
- CompeteHub: no rivalry arrivals, reputation factor or processing step (the arrival multiplier starts at 1).
- CompeteConfig: all rivalry settings and their help texts removed.
- Left for cleanup: lang keys `tcgshop.rivalry.*`, the rivalry text in CompeteConfig's help (one sentence), the
  "rivalry" word in the CompeteHub and CompeteState comments.
- Next: step 5 (seal, delivery drones, staff academy, prestige) and then the Empire (H10) and world generation (H12).


## P. Status 2026-12-04: step 5 in progress
- DONE: delivery drones (H6): `lategame/delivery` (PokeDelivery, DeliveryPanel), `lategame/staff/Drones`,
  `DroneEntity`, `DroneRenderer`, `DronesPanel`, the DRONE entity and its attributes, and their registrations.
  Left for cleanup: `StaffConfig` drone settings (`dronePrice`, `maxDrones`, `droneOrderSeconds`), the lang keys
  for drones and delivery, and `SalesHistory.CLERK_DRONE`.
- DONE: staff academy (H7): `lategame/staff/Academy`, `AcademyPanel`, its registrations and the course step in
  `StaffHub`. Left for cleanup: `StaffConfig` academy settings and lang keys.
- TODO: the seal system (H5: `lategame/mastersets` and the seal part of
  `lategame/ultimate`), prestige (H9: `lategame/prestige`).


## Q. Status 2026-12-04: seal (H5) DONE in code
- The seal mark (CLAIM_SEAL data component, SEAL_MASTER / SEAL_ULTIMATE, the seal tooltip, `CardExtras.seal`,
  `sealed`, `sealedBy`) removed. Master sets and the ultimate challenge keep their rewards: each is still claimed
  once per player (`claimed` / `done` in their saves). The master set and the ultimate challenge themselves stay.
- Note for the decision: a master-set copy or an ultimate slab is no longer marked, so it can be sold or traded
  and used again. Ask if the ultimate challenge should keep one-time copies.
- Left for cleanup: the lang keys `tcgshop.seal.*`, and the seal words in comments (CardExtras, MasterSets, UltimateChallenge).
- Next: prestige (H9, `lategame/prestige`).
