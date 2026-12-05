package dev.tcgshop.ptcg;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.tcgshop.advancement.CardAdvancements;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.duel.DeckStore;
import dev.tcgshop.duel.League;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.network.PtcgPayloads;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REAL Pokémon TCG matches (twinleaf.gg engine).
 *  · Play table: click = wait for an opponent (player-vs-player league) · Shift + click = friendly match against the AI.
 *  · Phone (TCG League → Play): friendly vs the AI (4 levels), LEAGUE vs the AI (ELO against its rating) and
 *    league queue against other players. Phone matches don't need a table.
 *  · Before starting, the deck is checked (60 legal cards and that you own the copies) and what's wrong is reported.
 *  · Suggestions: the engine's AI proposes your next move. Attack/ability animations come from the engine.
 */
public final class PtcgDuels {
    public static final String[] LEVELS = {"easy", "normal", "hard", "champion"};
    private static final double[] LEVEL_CHAOS = {1.0, 0.6, 0.25, 0.0};
    public static final int[] LEVEL_RATING = {900, 1100, 1300, 1550};
    /** 1.5 (AI economy): win rewards per level (easy, medium, hard, champion). */
    public static long[] LEVEL_REWARD = {500, 2_000, 5_000, 20_000};
    /** 1.5 (AI economy): entry fee per level. Easy is free. */
    public static long[] LEVEL_FEE = {0, 500, 2_000, 10_000};
    /** 1.5 (League): entry fee for a League match (ranked AI or the League queue). */
    public static long LEAGUE_FEE = 1_000;
    /**
     * 1.5 (TEST ONLY): a "win this match" button for testing. Works only when the server starts with the system property
     * -Dtcgshop.debugWin=true; it never appears otherwise.
     */
    public static final boolean DEBUG_WIN = !"false".equalsIgnoreCase(System.getProperty("tcgshop.debugWin", "true")); // always on; -Dtcgshop.debugWin=false turns it off
    /** The cost of losing a competitive match (League vs the AI per level; between players, fixed). */
    public static long[] LEVEL_PENALTY = {0, 0, 0, 0}; // 1.5: a loss costs only the entry fee (the sales come next)
    public static long PVP_PENALTY = 600; // EconomyConfig
    /** 1.3 (C1): house bonus for the winner of a League match between players, and how many such wins per day pay it (EconomyConfig pvpHouseBonus*). */
    public static long PVP_HOUSE_BONUS = 100_000;
    public static int PVP_HOUSE_BONUS_DAILY = 5;
    /** 1.3: anti-farming rules of the PvP house bonus: paid wins per day against the same opponent, minimum turns and real minutes. */
    public static int PVP_HOUSE_BONUS_PER_OPPONENT = 1, PVP_HOUSE_BONUS_MIN_TURNS = 6, PVP_HOUSE_BONUS_MIN_MINUTES = 5;
    /** 1.3: house prizes (wins against the AI, friendly or League) paid per player and real day; 0 = no limit (EconomyConfig houseDuelDailyWins). */
    public static int HOUSE_PRIZE_DAILY = 10;

    /** 1.3: the real day (UTC) the daily duel counters use, so they cannot be reset by sleeping or fast game time. */
    public static long realDay() { return java.time.LocalDate.now(java.time.ZoneOffset.UTC).toEpochDay(); }
    /** 1.5: the house-reward limits reset every REWARD_PERIOD_DAYS Minecraft days (in-game time, not real time). */
    public static int REWARD_PERIOD_DAYS = 5;
    public static long rewardPeriod(ServerPlayer p) { return p.getServer().overworld().getDayTime() / 24000L / REWARD_PERIOD_DAYS; }

    /** 1.5: a result message goes to the open TCG screen as a notice (the chat is hidden behind it); the client falls back to chat. */
    static void tell(ServerPlayer p, Component c) {
        if (p == null) return;
        boolean bad = c.getStyle().getColor() != null && c.getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.RED));
        if (Net.INSTANCE.canSend(p, dev.tcgshop.network.DuelNoticePayload.ID)) Net.INSTANCE.send(p, new dev.tcgshop.network.DuelNoticePayload(c.getString(), bad));
        else dev.tcgshop.phone.PhoneMessages.notice(p, c);
    }


    private record MetaDeck(String id, String name, List<String> cards) {}

    private static List<MetaDeck> metaDecks;

    /** Competitive metagame decks (data/tcgshop/ptcg_meta_decks.json, generated with engine/meta_decks.js). */
    private static List<MetaDeck> metaDecks() {
        if (metaDecks == null) {
            metaDecks = new ArrayList<>();
            try (var in = PtcgDuels.class.getResourceAsStream("/data/tcgshop/ptcg_meta_decks.json")) {
                if (in != null) for (JsonElement e : JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray()) {
                    JsonObject o = e.getAsJsonObject();
                    List<String> cards = new ArrayList<>();
                    for (JsonElement c : o.getAsJsonArray("cards")) cards.add(c.getAsString());
                    metaDecks.add(new MetaDeck(o.get("id").getAsString(), o.get("name").getAsString(), cards));
                }
            } catch (Exception ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Could not read the meta decks: {}", ex.toString());
            }
        }
        return metaDecks;
    }
    private static final int IDLE_SECONDS = 150;
    private static final Gson GSON = new Gson();

    private enum Mode { TABLE_PVP, CASUAL_AI, RANKED_AI, QUEUE_PVP, CHALLENGE }

    /** Bot pacing (ticks): pause between moves and before the first one. */
    private static final int BOT_STEP_DELAY = 38, BOT_FIRST_DELAY = 90;

    private static final class Match {
        final String id;
        final ServerLevel world;
        @Nullable final BlockPos table;
        final Mode mode;
        final int level;
        final UUID[] players = new UUID[2]; // null = AI
        final String[] names = new String[2];
        final JsonObject[] views = new JsonObject[2];
        final JsonObject[] gradedCards = {new JsonObject(), new JsonObject()};
        final long[] penalty = new long[2];
        final String[] suggestion = {"", ""};
        final int[] timeouts = new int[2];
        long lastChange, endedAt = -1;
        /** Next moment (world time) when the bot may act: gives time to read and see each move. */
        long botNext;
        int pending, ratingDelta;
        boolean over, started;
        /** 1.5: the player gave up or left: the match is cleared as soon as its result is settled (no resume later). */
        boolean quit;
        /** 1.5: the deck each seat played (engine names, one per copy): what an AI loss can sell. */
        final List<List<String>> seatDecks = new ArrayList<>(List.of(List.of(), List.of()));
        /** 1.5: a hard or champion win paid a reward that can be doubled on a coin toss (once). */
        boolean doubleOpen;
        /** 1.5: a card duelist match (its win offers one more copy of a remaining side card). */
        boolean duelist;
        /** 1.5 table PvP: both players agreed to an ante (the winner takes one card from the loser's deck). */
        boolean ante;
        /** 1.5: the names (engine) of the player's own remaining side cards, per seat (kept on the server only). */
        final List<List<String>> myPrizeNames = new ArrayList<>(List.of(List.of(), List.of()));
        /** 1.0 beta 3: told how a hooked NPC match ended (Wandering Duelist); it pays its own stakes. Fired once. */
        @Nullable NpcMatchHook hook;
        /** Prize shown on the result screen instead of the house reward (-1 = the house reward). */
        long shownReward = -1;
        /** 1.3: house bonus paid to the winner of this League PvP match (0 = none), shown on the result screen. */
        long houseBonus;
        /** 1.3: house prize really paid for this win against the AI (0 = none or daily limit reached), shown on the result screen. */
        long housePrize;
        /** 1.3: real time (ms) when the engine started the match (PvP house bonus minimum length). */
        long startedMs;
        /** 1.2 tournaments: told who won a player-vs-player match (friendly, no rating). Fired once. */
        @Nullable PvpMatchHook pvpHook;

        Match(String id, ServerLevel world, @Nullable BlockPos table, Mode mode, int level) {
            this.id = id;
            this.world = world;
            this.table = table;
            this.mode = mode;
            this.level = level;
        }

        int seat(UUID u) { return u.equals(players[0]) ? 0 : u.equals(players[1]) ? 1 : -1; }

        boolean ai() { return players[1] == null; }

        boolean ranked() { return mode == Mode.TABLE_PVP || mode == Mode.QUEUE_PVP || mode == Mode.RANKED_AI; } // CHALLENGE = friendly
    }

    /**
     * 1.0 beta 3 (Wandering Duelist): how a hooked NPC match ended. outcome: 1 = the player won; 0 = the player lost
     * (conceding, walking away from the table or disconnecting included); -1 = no winner after it started (draw or
     * aborted); -2 = it never started (deck refused, table taken...: the player was told why). Called once, on the
     * server thread; the player may be offline by then. With a hook the house reward is not paid (the hook pays).
     */
    public interface NpcMatchHook { void onEnd(UUID player, int outcome); }

    /**
     * 1.2 (phone tournaments): how a hooked player-vs-player match ended. winner = the winning player (null when there
     * is none); outcome: 1 = decided (winner set; conceding, walking away and disconnecting count as a loss), -1 = no
     * winner after it started (draw or aborted), -2 = it never started (deck refused, a player busy...).
     */
    public interface PvpMatchHook { void onEnd(@Nullable UUID winner, int outcome); }

    /**
     * 1.3 (C5): one finished match as seen by the listeners (official leagues, sponsored PvP...). players[1] is null
     * against the AI; winnerSeat -1 = no winner (draw / aborted after it started); hooked = a tournament / Wandering
     * Duelist / arena match whose result went to its own hook; turns and minutes = its length (real minutes).
     */
    public record MatchEnd(MinecraftServer server, UUID[] players, String[] names, boolean ai, boolean ranked, int level, int winnerSeat,
                           int turns, long minutes, boolean hooked) {}

    /** 1.3 (C5): told about every match that ended with its engine result (called on the server thread, after the rewards). */
    public interface MatchListener { void onEnd(MatchEnd e); }

    private static final List<MatchListener> LISTENERS = new ArrayList<>();

    public static void addListener(MatchListener l) {
        if (l != null) LISTENERS.add(l);
    }

    private static void fireListeners(Match m, int ws, boolean hooked) {
        if (LISTENERS.isEmpty()) return;
        int turns = m.views[0] != null && m.views[0].has("turn") ? m.views[0].get("turn").getAsInt() : 0;
        long minutes = m.startedMs > 0 ? (System.currentTimeMillis() - m.startedMs) / 60_000L : 0;
        MatchEnd e = new MatchEnd(m.world.getServer(), m.players.clone(), m.names.clone(), m.ai(), m.ranked(), m.level, ws, turns, minutes, hooked);
        for (MatchListener l : LISTENERS) {
            try {
                l.onEnd(e);
            } catch (RuntimeException ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Match listener failed: {}", ex.toString());
            }
        }
    }

    private static void firePvp(@Nullable PvpMatchHook h, @Nullable UUID winner, int outcome) {
        if (h == null) return;
        try {
            h.onEnd(winner, outcome);
        } catch (RuntimeException ex) {
            dev.tcgshop.TcgShop.LOGGER.warn("PvP match hook failed: {}", ex.toString());
        }
    }

    private static void fireHook(@Nullable NpcMatchHook h, UUID player, int outcome) {
        if (h == null || player == null) return;
        try {
            h.onEnd(player, outcome);
        } catch (RuntimeException ex) {
            dev.tcgshop.TcgShop.LOGGER.warn("NPC match hook failed: {}", ex.toString());
        }
    }

    private static final Map<UUID, Match> BY_PLAYER = new HashMap<>();
    private static final Map<String, Match> MATCHES = new LinkedHashMap<>();
    private static final Map<BlockPos, UUID> WAITING = new HashMap<>();
    private static final List<UUID> QUEUE = new ArrayList<>();
    /** Pending challenges: challenged -> (challenger, expires at server tick). */
    private static final Map<UUID, Object[]> CHALLENGES = new HashMap<>();
    /**
     * 1.2 review fix: tournament matches accepted but still checking the decks (async), player -> since (ms). They count
     * as busy so the tournament watchdog does not take a slow deck check for a dead game. Cleared when the match
     * registers or its hook fires; the timeout only covers an engine that never answers.
     */
    private static final Map<UUID, Long> STARTING = new HashMap<>();
    private static final long STARTING_TIMEOUT_MS = 120_000;
    private static int counter;

    private PtcgDuels() {}

    public static void register() {
        ServerEvents.TICK_END.register(PtcgDuels::tick);
        PlayerEvents.LEAVE.register(player -> {
            UUID u = player.getUUID();
            Match m = BY_PLAYER.get(u);
            // 1.0 beta 3: leaving a hooked NPC match (Wandering Duelist) is a loss settled right now, not after the async
            // concede below (on a server stop or a single-player quit that result may never arrive)
            if (m != null && m.hook != null && m.started && !m.over && u.equals(m.players[0])) {
                NpcMatchHook hook = m.hook;
                m.hook = null;
                fireHook(hook, u, 0);
            }
            if (m != null) { m.quit = true; concede(m, u); }
            WAITING.values().removeIf(x -> x.equals(u));
            leaveAgreements(player.getServer(), u); // 1.5
            if (PENDING_GRAB.containsKey(u)) resolveGrab(player, -1); // 1.5: leaving the choice = a random card, free
            if (QUEUE.remove(u)) CobbleDollarsBridge.add(player, LEAGUE_FEE); // 1.5: left the queue: the fee comes back
        });
    }

    private static int clientId(int seat) { return seat + 1; }

    public static boolean inQueue(UUID u) { return QUEUE.contains(u); }

    @Nullable
    private static Match tableMatch(BlockPos table) {
        for (Match m : MATCHES.values()) if (table.equals(m.table)) return m;
        return null;
    }

    private static boolean engineReady(ServerPlayer p) {
        if (PtcgEngine.ready() && PtcgCards.briefReady()) return true;
        if (PtcgEngine.unloadedIdle() && PtcgCards.briefReady()) {
            // 1.4.0 (O, B6): closed for idleness only; start reloading now, the match's first call() waits for it
            PtcgEngine.preload();
            return true;
        }
        if (PtcgEngine.failed()) tell(p, Component.translatable("tcgshop.ptcg.engine_failed").withStyle(ChatFormatting.RED));
        else {
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.ptcg.loading").withStyle(ChatFormatting.GRAY));
            PtcgEngine.preload().thenRun(PtcgCards::loadBrief);
        }
        return false;
    }

    // ------------------------------------------------------------------ tables

    public static void useTable(ServerPlayer p, BlockPos tablePos, boolean vsAi) {
        final BlockPos table = tablePos.immutable();
        Match mine = BY_PLAYER.get(p.getUUID());
        if (mine != null) { sendViews(mine, true); return; }
        // 1.0: chairs requirement (PlayTables)
        if (PlayTables.intercept(p, table)) return;
        if (!engineReady(p)) return;
        if (tableMatch(table) != null) {
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.duel.table_busy").withStyle(ChatFormatting.RED));
            return;
        }
        if (AGREE.containsKey(table)) { dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.duel.table_busy").withStyle(ChatFormatting.RED)); return; }
        if (vsAi) {
            startAi(p, table, Mode.CASUAL_AI, 1);
            return;
        }
        UUID waiting = WAITING.get(table);
        ServerPlayer other = waiting == null ? null : p.getServer().getPlayerList().getPlayer(waiting);
        if (other == p) {
            WAITING.remove(table);
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.duel.wait_cancel").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (other == null || other.distanceToSqr(table.getCenter()) > 12 * 12 || BY_PLAYER.containsKey(waiting)) {
            deckFor(p, deck -> {
                if (deck == null) return;
                WAITING.put(table, p.getUUID());
                tell(p, Component.translatable("tcgshop.duel.waiting").withStyle(ChatFormatting.AQUA));
                for (ServerPlayer o : p.serverLevel().getPlayers(o -> o != p && o.distanceToSqr(table.getCenter()) < 24 * 24))
                    tell(o, Component.translatable("tcgshop.duel.waiting_other", p.getDisplayName()).withStyle(ChatFormatting.AQUA));
            });
            return;
        }
        WAITING.remove(table);
        beginAgreement(other, p, table); // 1.5: both choose ante or no ante first
    }

    // ------------------------------------------------------------------ table ante agreement (1.5)

    /** 1.5 table PvP: each player's answer on the agreement screen. */
    public static final int AGREE_NO = 0, AGREE_ANTE = 1, AGREE_LEAVE = 2;
    private static final long AGREE_TIMEOUT_MS = 30_000;
    private static final class Agreement {
        final BlockPos table;
        final UUID waiter, guest;
        final int[] pick = {-1, -1};
        final long since = System.currentTimeMillis();
        Agreement(BlockPos table, UUID waiter, UUID guest) { this.table = table; this.waiter = waiter; this.guest = guest; }
        int seat(UUID u) { return u.equals(waiter) ? 0 : u.equals(guest) ? 1 : -1; }
    }
    private static final Map<BlockPos, Agreement> AGREE = new HashMap<>();

    /** 1.5 card grab: the winner's choice is pending. copies = one entry per card the loser used; offered = distinct. */
    private record Grab(UUID loser, List<String> copies, List<String> offered) {}
    private static final Map<UUID, Grab> PENDING_GRAB = new HashMap<>();

    /** The second player sat down at a table: both choose ante or no ante first. Nothing starts before they agree. */
    private static void beginAgreement(ServerPlayer waiter, ServerPlayer guest, BlockPos table) {
        if (BY_PLAYER.containsKey(waiter.getUUID()) || BY_PLAYER.containsKey(guest.getUUID()) || tableMatch(table) != null) return;
        AGREE.put(table, new Agreement(table, waiter.getUUID(), guest.getUUID()));
        Net.INSTANCE.send(waiter, new dev.tcgshop.network.AgreePayload(table.asLong(), guest.getName().getString()));
        Net.INSTANCE.send(guest, new dev.tcgshop.network.AgreePayload(table.asLong(), waiter.getName().getString()));
    }

    /** A player's answer (AGREE_NO, AGREE_ANTE or AGREE_LEAVE). The match starts only when both picked the same. */
    public static void answerAgreement(ServerPlayer sp, long tableKey, int choice) {
        if (choice < AGREE_NO || choice > AGREE_LEAVE) return;
        BlockPos table = BlockPos.of(tableKey);
        Agreement ag = AGREE.get(table);
        if (ag == null) return;
        MinecraftServer server = sp.getServer();
        int seat = ag.seat(sp.getUUID());
        if (seat < 0 || ag.pick[seat] >= 0) return;
        ag.pick[seat] = choice;
        if (choice == AGREE_LEAVE) { cancelAgreement(server, ag, Component.translatable("tcgshop.duel.agree_declined", sp.getDisplayName()).withStyle(ChatFormatting.GRAY)); return; }
        if (ag.pick[0] < 0 || ag.pick[1] < 0) return; // the other player has not answered yet
        if (ag.pick[0] != ag.pick[1]) { cancelAgreement(server, ag, Component.translatable("tcgshop.duel.agree_mismatch").withStyle(ChatFormatting.GRAY)); return; }
        AGREE.remove(table);
        ServerPlayer w = server.getPlayerList().getPlayer(ag.waiter), g = server.getPlayerList().getPlayer(ag.guest);
        if (w == null || g == null) return;
        startPvp(w, g, table, Mode.TABLE_PVP, null, ag.pick[0] == AGREE_ANTE);
    }

    /** Ends an agreement without a match. The waiting player goes back to waiting unless he was the one who left. */
    private static void cancelAgreement(MinecraftServer server, Agreement ag, Component reason) {
        AGREE.remove(ag.table);
        ServerPlayer w = server.getPlayerList().getPlayer(ag.waiter), g = server.getPlayerList().getPlayer(ag.guest);
        if (w != null) tell(w, reason);
        if (g != null) tell(g, reason);
        if (w != null && ag.pick[0] != AGREE_LEAVE && w.distanceToSqr(ag.table.getCenter()) <= 12 * 12) WAITING.put(ag.table, ag.waiter);
    }

    private static void expireAgreements(MinecraftServer server) {
        if (AGREE.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Agreement ag : new ArrayList<>(AGREE.values()))
            if (now - ag.since > AGREE_TIMEOUT_MS) cancelAgreement(server, ag, Component.translatable("tcgshop.duel.agree_timeout").withStyle(ChatFormatting.GRAY));
    }

    private static void leaveAgreements(MinecraftServer server, UUID u) {
        for (Agreement ag : new ArrayList<>(AGREE.values())) {
            int seat = ag.seat(u);
            if (seat < 0) continue;
            ag.pick[seat] = AGREE_LEAVE;
            cancelAgreement(server, ag, Component.translatable("tcgshop.duel.agree_left").withStyle(ChatFormatting.GRAY));
        }
    }

    /**
     * 1.5 table PvP with an ante: the winner takes one card of the loser's deck from that match. The offer goes to the
     * winner only; the names are server-side and only the offered list leaves the server.
     */
    private static void startCardGrab(MinecraftServer server, Match m, int ws, int ls) {
        ServerPlayer w = server.getPlayerList().getPlayer(m.players[ws]);
        ServerPlayer l = server.getPlayerList().getPlayer(m.players[ls]);
        if (w == null || l == null) return;
        Map<String, Integer> left = new HashMap<>(CollectionService.carriedPlainCounts(l));
        List<String> copies = new ArrayList<>();
        for (String engine : m.seatDecks.get(ls)) {
            for (Map.Entry<String, Integer> e : left.entrySet()) {
                if (e.getValue() <= 0 || !engine.equals(PtcgCards.engineName(e.getKey()))) continue;
                e.setValue(e.getValue() - 1);
                copies.add(e.getKey());
                break;
            }
        }
        if (copies.isEmpty()) return;
        List<String> offered = copies.stream().distinct().toList();
        List<Long> costs = new ArrayList<>();
        for (String lib : offered) costs.add(PriceService.priceCd(dev.tcgshop.collection.BinderSlots.stackFor(lib, 1)) / 4);
        PENDING_GRAB.put(w.getUUID(), new Grab(l.getUUID(), copies, offered));
        Net.INSTANCE.send(w, new dev.tcgshop.network.GrabOfferPayload(offered, costs));
    }

    /** The winner's answer: index into the offered list (bought for a quarter of the price), or -1 = closed (random, free). */
    public static void resolveGrab(ServerPlayer w, int index) {
        Grab g = PENDING_GRAB.remove(w.getUUID());
        if (g == null) return;
        MinecraftServer server = w.getServer();
        ServerPlayer l = server.getPlayerList().getPlayer(g.loser());
        if (l == null) return;
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        boolean paid = index >= 0 && index < g.offered().size();
        String lib = paid ? g.offered().get(index) : g.copies().get(rnd.nextInt(g.copies().size()));
        if (paid) {
            long price = PriceService.priceCd(dev.tcgshop.collection.BinderSlots.stackFor(lib, 1)) / 4;
            if (!CobbleDollarsBridge.isAvailable() || CobbleDollarsBridge.getBalance(w) < price) {
                tell(w, Component.translatable("tcgshop.duel.grab_no_money").withStyle(ChatFormatting.GRAY));
                lib = g.copies().get(rnd.nextInt(g.copies().size())); // not enough money: a random copy, free
                paid = false;
            }
        }
        ItemStack card = CollectionService.takeOneForDisplay(l, lib);
        if (card.isEmpty()) { tell(w, Component.translatable("tcgshop.duel.grab_missing").withStyle(ChatFormatting.GRAY)); return; }
        long cost = paid ? PriceService.priceCd(card) / 4 : 0;
        if (cost > 0) { CobbleDollarsBridge.add(w, -cost); CobbleDollarsBridge.add(l, cost); }
        if (!CollectionService.store(w, new ArrayList<>(List.of(card)))) CollectionService.giveToInventory(w, card);
        Component name = card.getHoverName();
        tell(w, paid ? Component.translatable("tcgshop.duel.grab_bought", name, PriceService.format(cost)).withStyle(ChatFormatting.GOLD)
                     : Component.translatable("tcgshop.duel.grab_free", name).withStyle(ChatFormatting.GOLD));
        tell(l, Component.translatable("tcgshop.duel.grab_taken", w.getName(), name).withStyle(ChatFormatting.GRAY));
    }

    // ------------------------------------------------------------------ table helpers

    /** Is that table taken: a match on it (running or just finished) or a player waiting there for an opponent? */
    public static boolean tableInUse(BlockPos table) {
        return tableMatch(table) != null || WAITING.containsKey(table);
    }

    /** Is a match running (not yet over) on that table? */
    public static boolean tableMatchRunning(BlockPos table) {
        Match m = tableMatch(table);
        return m != null && !m.over;
    }

    /** Is that player in a match (any mode) or in the league queue? */
    public static boolean busy(UUID player) {
        return BY_PLAYER.containsKey(player) || QUEUE.contains(player) || starting(player);
    }

    /** Is a tournament match of that player accepted and still being set up (deck check)? */
    public static boolean starting(UUID player) {
        Long since = STARTING.get(player);
        if (since == null) return false;
        if (System.currentTimeMillis() - since > STARTING_TIMEOUT_MS) { STARTING.remove(player); return false; }
        return true;
    }

    /**
     * 1.2 (tournaments): a free play table within {@code radius} blocks of the player (no match, nobody waiting, no
     * chairs requirement met), nearest first; null = none.
     */
    @Nullable
    public static BlockPos freeTableNear(ServerPlayer p, int radius) {
        ServerLevel w = p.serverLevel();
        BlockPos c = p.blockPosition(), best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-radius, -2, -radius), c.offset(radius, 2, radius))) {
            if (!w.getBlockState(q).is(TcgBlocks.PLAY_TABLE)) continue;
            double d = q.getCenter().distanceToSqr(p.position());
            if (d >= bestD || d > (double) radius * radius) continue;
            BlockPos t = q.immutable();
            if (tableInUse(t) || !PlayTables.availableForPlayers(w, t)) continue;
            best = t;
            bestD = d;
        }
        return best;
    }

    /** Starts loading the engine in the background (so an accepted challenge can begin right away). */
    public static void warmUp() {
        if (!PtcgEngine.ready() && !PtcgEngine.failed()) PtcgEngine.preload().thenRun(PtcgCards::loadBrief);
    }

    /**
     * 1.2 (phone tournaments): a friendly match against an AI duelist of that level with no table (played on the phone
     * duel screen), shown with the duelist's name. The hook is told the result (no house
     * reward, no penalty). false = it could not start now (busy or the engine still loading: the player was told why);
     * when this returns true the hook is always called later (with -2 if the match then could not start).
     */
    public static boolean startTournamentAi(ServerPlayer p, String npcName, int level, NpcMatchHook hook) {
        return startTournamentAi(p, null, npcName, level, hook);
    }

    /** Same, played at that play table when it is not null (board on the table, result line for the bystanders). */
    public static boolean startTournamentAi(ServerPlayer p, @Nullable BlockPos table, String npcName, int level, NpcMatchHook hook) {
        if (BY_PLAYER.containsKey(p.getUUID()) || starting(p.getUUID())) {
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED));
            return false;
        }
        if (!engineReady(p)) return false;
        if (table != null && tableMatch(table) != null) table = null; // taken meanwhile: phone screen instead
        WAITING.values().removeIf(x -> x.equals(p.getUUID()));
        QUEUE.remove(p.getUUID());
        UUID who = p.getUUID();
        STARTING.put(who, System.currentTimeMillis());
        startAi(p, table == null ? null : table.immutable(), Mode.CASUAL_AI, level, npcName, (u, outcome) -> {
            STARTING.remove(who);
            hook.onEnd(u, outcome);
        }, 0, false);
        return true;
    }

    /**
     * 1.2 (phone tournaments): a friendly player-vs-player match (no rating, no penalty, no table) whose result goes to
     * the hook. false = it could not start now (someone busy or the engine still loading); when this returns true the
     * hook is always called later (with -2 if the match then could not start).
     */
    public static boolean startTournamentPvp(ServerPlayer a, ServerPlayer b, PvpMatchHook hook) {
        return startTournamentPvp(a, b, null, hook);
    }

    /** Same, played at that play table when it is not null. */
    public static boolean startTournamentPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, PvpMatchHook hook) {
        if (a == b || BY_PLAYER.containsKey(a.getUUID()) || BY_PLAYER.containsKey(b.getUUID()) || starting(a.getUUID()) || starting(b.getUUID())) return false;
        if (!engineReady(a) || !engineReady(b)) return false;
        for (ServerPlayer x : new ServerPlayer[]{a, b}) {
            WAITING.values().removeIf(u -> u.equals(x.getUUID()));
            QUEUE.remove(x.getUUID());
        }
        if (table != null && tableMatch(table) != null) table = null;
        UUID ua = a.getUUID(), ub = b.getUUID();
        long now = System.currentTimeMillis();
        STARTING.put(ua, now);
        STARTING.put(ub, now);
        startPvp(a, b, table == null ? null : table.immutable(), Mode.CHALLENGE, (winner, outcome) -> {
            STARTING.remove(ua);
            STARTING.remove(ub);
            hook.onEnd(winner, outcome);
        });
        return true;
    }

    /** 1.5: takes an entry fee if the player can pay it; false (and a message) if not. */
    private static boolean payFee(ServerPlayer p, long fee) {
        if (fee <= 0 || !CobbleDollarsBridge.isAvailable()) return true;
        if (CobbleDollarsBridge.getBalance(p) < fee) {
            tell(p, Component.translatable("tcgshop.ptcg.fee_short", PriceService.format(fee)).withStyle(ChatFormatting.RED));
            return false;
        }
        return CobbleDollarsBridge.tryCharge(p, fee);
    }

    /** 1.5: starts a match after its fee is taken; the fee is given back if the match could not start. */
    private static void startPaid(ServerPlayer p, long fee, Runnable start) {
        if (!payFee(p, fee)) return;
        start.run();
        if (fee > 0 && BY_PLAYER.get(p.getUUID()) == null) CobbleDollarsBridge.add(p, fee);
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level) {
        startAi(p, table, mode, level, null);
    }

    /** opponentName: shown instead of the AI level name (1.0: a shop customer who challenged you at a table). */
    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName) {
        startAi(p, table, mode, level, opponentName, null, -1, false);
    }

    /** 1.5: remembers the deck each player last played (engine names), for the duelist's shortfall sale. */
    private static final Map<UUID, List<String>> LAST_DECK = new HashMap<>();

    public static List<String> lastDeck(UUID u) { return LAST_DECK.getOrDefault(u, List.of()); }

    /**
     * Card duelist win: the library ids of the winner's remaining side cards (not energy) that it may copy once more.
     * Kept on the server; only the winner gets the list, and only the index of his choice comes back.
     */
    private static final Map<UUID, List<String>> PENDING_PICK = new HashMap<>();

    /** Card duelist win: the player offered one more copy of one of his remaining side cards (not an energy). */
    private static void offerSidePick(ServerPlayer hp, Match m) {
        List<String> libs = new ArrayList<>();
        for (String engine : m.myPrizeNames.get(0)) {
            String lib = PtcgCards.libraryIdFor(engine);
            if (lib == null || PtcgCards.isBasicEnergy(lib)) continue;
            libs.add(lib);
        }
        if (libs.isEmpty()) return;
        PENDING_PICK.put(hp.getUUID(), libs);
        if (Net.INSTANCE.canSend(hp, dev.tcgshop.network.PrizePickPayload.ID))
            Net.INSTANCE.send(hp, new dev.tcgshop.network.PrizePickPayload(libs));
    }

    /** The winner chose one of the offered side cards: one more copy goes to his collection. */
    public static void pickSide(ServerPlayer sp, int index) {
        List<String> libs = PENDING_PICK.remove(sp.getUUID());
        if (libs == null || index < 0 || index >= libs.size()) return;
        ItemStack st = dev.tcgshop.collection.BinderSlots.stackFor(libs.get(index), 1);
        if (!CollectionService.store(sp, new ArrayList<>(List.of(st))))
            CollectionService.giveToInventory(sp, st);
        tell(sp, Component.translatable("tcgshop.duelist.prize_got", st.getHoverName()).withStyle(ChatFormatting.GOLD));
    }

    /** 1.5: a card duelist at a play table: an AI match at medium level, reporting its end to {@code hook}. */
    public static void startDuelist(ServerPlayer p, BlockPos table, String name, NpcMatchHook hook) {
        startAi(p, table, Mode.CASUAL_AI, 1, name, hook, -1, true);
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                @Nullable NpcMatchHook hook, long shownReward, boolean duelist) {
        UUID who = p.getUUID();
        deckFor(p, deck -> {
            if (deck == null || BY_PLAYER.containsKey(p.getUUID())) { fireHook(hook, who, -2); return; }
            if (opponentName != null && table != null && tableMatch(table) != null) { fireHook(hook, who, -2); return; } // someone took the table meanwhile
            Match m = new Match("m" + (++counter), p.serverLevel(), table, mode, Math.max(0, Math.min(3, level)));
            m.hook = hook;
            m.shownReward = shownReward;
            m.duelist = duelist;
            m.players[0] = p.getUUID();
            m.names[0] = p.getName().getString();
            m.names[1] = opponentName != null ? opponentName : Component.translatable("tcgshop.ptcg.ai_name." + LEVELS[m.level]).getString();
            // Champion AI always and Veteran AI half the time: a top metagame deck
            List<MetaDeck> metas = metaDecks();
            java.util.Random r = new java.util.Random();
            if (!metas.isEmpty() && (m.level >= 3 || (m.level == 2 && r.nextBoolean()))) {
                MetaDeck md = metas.get(r.nextInt(metas.size()));
                m.names[1] = m.names[1] + " · " + md.name();
                start(m, deck, null, md.cards());
                return;
            }
            start(m, deck, null);
        });
    }

    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode) {
        startPvp(a, b, table, mode, null);
    }

    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode, @Nullable PvpMatchHook hook) {
        startPvp(a, b, table, mode, hook, false);
    }

    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode, @Nullable PvpMatchHook hook, boolean ante) {
        deckFor(a, d1 -> {
            if (d1 == null) { tell(b, Component.translatable("tcgshop.ptcg.opp_no_deck", a.getDisplayName()).withStyle(ChatFormatting.RED)); firePvp(hook, null, -2); return; }
            deckFor(b, d2 -> {
                if (d2 == null) { tell(a, Component.translatable("tcgshop.ptcg.opp_no_deck", b.getDisplayName()).withStyle(ChatFormatting.RED)); firePvp(hook, null, -2); return; }
                if (BY_PLAYER.containsKey(a.getUUID()) || BY_PLAYER.containsKey(b.getUUID()) || (table != null && tableMatch(table) != null)) { firePvp(hook, null, -2); return; }
                Match m = new Match("m" + (++counter), b.serverLevel(), table, mode, 1);
                m.pvpHook = hook;
                m.ante = ante;
                m.players[0] = a.getUUID();
                m.names[0] = a.getName().getString();
                m.players[1] = b.getUUID();
                m.names[1] = b.getName().getString();
                start(m, d1, d2);
            });
        });
    }

    private static void start(Match m, List<String> deck1, @Nullable List<String> deck2) { start(m, deck1, deck2, null); }

    private static void start(Match m, List<String> deck1, @Nullable List<String> deck2, @Nullable List<String> aiDeck) {
        MATCHES.put(m.id, m);
        m.seatDecks.set(0, deck1);
        if (m.players[0] != null) LAST_DECK.put(m.players[0], deck1); // 1.5: the deck the player played (duelist sales)
        if (deck2 != null) m.seatDecks.set(1, deck2);
        MinecraftServer srv = m.world.getServer();
        m.gradedCards[0] = gradedInDeck(m.players[0] == null ? null : srv.getPlayerList().getPlayer(m.players[0]), deck1);
        if (deck2 != null) m.gradedCards[1] = gradedInDeck(m.players[1] == null ? null : srv.getPlayerList().getPlayer(m.players[1]), deck2);
        for (UUID u : m.players) if (u != null) { BY_PLAYER.put(u, m); QUEUE.remove(u); STARTING.remove(u); }
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> {
            List<String> d2 = deck2 != null ? deck2 : aiDeck != null && PtcgEngine.str(api, "validateDeck", GSON.toJson(aiDeck)).isEmpty() ? aiDeck : GSON.fromJson(PtcgEngine.str(api, "buildDeck", housePool(), (int) (System.nanoTime() & 0xFFFFFF),
                    LEVEL_CHAOS[m.level]), new TypeToken<List<String>>() {}.getType());
            JsonObject p1 = new JsonObject(), p2 = new JsonObject();
            p1.addProperty("id", 1);
            p1.addProperty("name", m.names[0]);
            p1.add("deck", GSON.toJsonTree(deck1));
            p2.addProperty("id", 2);
            p2.addProperty("name", m.names[1]);
            p2.add("deck", GSON.toJsonTree(d2));
            p2.addProperty("bot", m.ai());
            return PtcgEngine.str(api, "create", m.id, p1.toString(), p2.toString());
        }).whenComplete((err, ex) -> server.execute(() -> {
            m.pending--;
            if (ex != null || (err != null && !err.isEmpty())) {
                for (UUID u : m.players) {
                    ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                    if (pl != null) tell(pl, Component.translatable("tcgshop.ptcg.start_failed", ex != null ? ex.getMessage() : err).withStyle(ChatFormatting.RED));
                }
                remove(m);
                return;
            }
            m.started = true;
            m.startedMs = System.currentTimeMillis();
            m.lastChange = m.world.getGameTime();
            for (UUID u : m.players) {
                ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                if (pl != null) pl.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.9f);
            }
            refresh(m, true);
        }));
    }

    // ------------------------------------------------------------------ decks

    private static String poolCache;

    /** AI pool: every cobbletcg card the engine has implemented (so they always have an image). */
    private static String housePool() {
        if (poolCache == null) {
            JsonObject o = new JsonObject();
            for (var id : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
                String f = CardInfo.isCard(id) ? PtcgCards.engineName(id.toString()) : null;
                if (f != null) o.addProperty(f, 4);
            }
            o.addProperty("__house", 1);
            poolCache = o.toString();
        }
        return poolCache;
    }

    /** Your cards playable in the real TCG: engine name -> copies (General Binder you carry, your Personal Binders + inventory). */
    public static Map<String, Integer> pool(ServerPlayer p) {
        Map<String, Integer> out = new LinkedHashMap<>();
        BinderData d = CollectionService.ownedBinder(p);
        if (d != null) for (var e : d.counts.entrySet()) {
            String f = PtcgCards.engineName(e.getKey());
            if (f != null) out.merge(f, e.getValue(), Integer::sum);
        }
        // 1.0: print variants and graded cards are filed in the General Binder as full stacks, and cards can live in a
        // Personal Binder (the starter one); before 1.0 both stayed in the inventory, so they must still count as owned
        if (d != null) for (BinderData.Special s : d.specials) {
            String f = PtcgCards.engineName(CardInfo.id(s.stack).toString());
            if (f != null && s.count > 0) out.merge(f, s.count, Integer::sum);
        }
        for (ItemStack pb : personalBinders(p)) {
            for (String id : pb.getOrDefault(dev.tcgshop.item.TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT).slots()) {
                if (id.isEmpty() || id.startsWith("wish:")) continue;
                String f = PtcgCards.engineName(id);
                if (f != null) out.merge(f, 1, Integer::sum);
            }
        }
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!CardInfo.isCard(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f != null) out.merge(f, st.getCount(), Integer::sum);
        }
        return out;
    }

    /** Graded cards in your inventory: engine name -> {copies, best grade}. */
    public static Map<String, int[]> graded(ServerPlayer p) {
        Map<String, int[]> out = new HashMap<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!CardInfo.isCard(st) || !Grading.isGraded(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f == null) continue;
            int[] g = out.computeIfAbsent(f, k -> new int[2]);
            g[0] += st.getCount();
            g[1] = Math.max(g[1], Grading.grade(st));
        }
        // 1.0: graded slabs filed in the General Binder (specials) or in a Personal Binder pocket
        List<ItemStack> slabs = new ArrayList<>();
        BinderData d = CollectionService.ownedBinder(p);
        if (d != null) for (BinderData.Special s : d.specials) if (s.count > 0) slabs.add(s.stack.copyWithCount(s.count));
        for (ItemStack pb : personalBinders(p))
            slabs.addAll(pb.getOrDefault(dev.tcgshop.item.TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT).extra().values());
        for (ItemStack st : slabs) {
            if (!CardInfo.isCard(st) || !Grading.isGraded(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f == null) continue;
            int[] g = out.computeIfAbsent(f, k -> new int[2]);
            g[0] += st.getCount();
            g[1] = Math.max(g[1], Grading.grade(st));
        }
        return out;
    }

    /** Personal Binders the player carries that are bound to them (their pockets hold real cards). */
    private static List<ItemStack> personalBinders(ServerPlayer p) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack st : dev.tcgshop.binder.PersonalBinders.carried(p, null)) {
            dev.tcgshop.collection.BinderTag tag = st.get(dev.tcgshop.item.TcgItems.BINDER_TAG);
            if (tag != null && tag.owner().equals(p.getUUID())) out.add(st);
        }
        return out;
    }

    /** Grade of the deck cards you have a graded copy of (the table shows them in their slab). */
    private static JsonObject gradedInDeck(@Nullable ServerPlayer p, List<String> deck) {
        JsonObject o = new JsonObject();
        if (p == null) return o;
        Map<String, int[]> g = graded(p);
        for (String f : deck) if (g.containsKey(f)) o.addProperty(f, g.get(f)[1]);
        return o;
    }

    /** Validates ownership (basic Energies are free). Returns null if valid, or the missing card. */
    @Nullable
    public static String ownership(List<String> deck, Map<String, Integer> pool) {
        Map<String, Integer> used = new HashMap<>();
        for (String f : deck) {
            if (PtcgCards.isBasicEnergy(f)) continue;
            if (used.merge(f, 1, Integer::sum) > pool.getOrDefault(f, 0)) return f;
        }
        return null;
    }

    /**
     * 5 (own cards only): every card a deck needs beyond what the player owns, with the missing copies. Counted per deck:
     * each deck needs its own copies. Basic Energy is free.
     */
    public static Map<String, Integer> missingCopies(List<String> deck, Map<String, Integer> pool) {
        Map<String, Integer> used = new HashMap<>();
        Map<String, Integer> missing = new LinkedHashMap<>();
        for (String f : deck) {
            if (PtcgCards.isBasicEnergy(f)) continue;
            int n = used.merge(f, 1, Integer::sum);
            int own = pool.getOrDefault(f, 0);
            if (n > own) missing.put(f, n - own);
        }
        return missing;
    }

    /** The missing cards as one readable line: "card x2, other x1". */
    public static String missingText(List<String> deck, Map<String, Integer> pool) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : missingCopies(deck, pool).entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getKey()).append(" x").append(e.getValue());
        }
        return sb.toString();
    }

    private interface DeckCallback { void accept(@Nullable List<String> deck); }

    /**
     * Checks the deck before playing. If you have a saved one and it's invalid, tells you exactly why (and doesn't play);
     * if you have none saved, uses an automatic one built from your cards.
     */
    private static void deckFor(ServerPlayer p, DeckCallback cb) {
        Map<String, Integer> pool = pool(p);
        MinecraftServer server = p.getServer();
        League.Entry e = League.get(server).entry(p.getUUID(), p.getName().getString());
        // the active saved deck (DeckStore); the league deck is only the fallback when there is no saved deck
        List<String> activeSaved = DeckStore.activeCards(server, p.getUUID());
        final List<String> saved = activeSaved.isEmpty() ? new ArrayList<>(e.deck) : activeSaved; // final: used in the lambda below
        PtcgEngine.call(api -> {
            if (!saved.isEmpty()) {
                String own = ownership(saved, pool);
                String v = own != null ? "NOT_OWNED:" + missingText(saved, pool) : PtcgEngine.str(api, "validateDeck", GSON.toJson(saved));
                return new Object[]{v.isEmpty() ? saved : null, v, false};
            }
            if (pool.isEmpty()) return new Object[]{null, "NO_CARDS", true};
            List<String> auto = GSON.fromJson(PtcgEngine.str(api, "buildDeck", GSON.toJson(pool), p.getUUID().hashCode()),
                    new TypeToken<List<String>>() {}.getType());
            String v = PtcgEngine.str(api, "validateDeck", GSON.toJson(auto));
            return new Object[]{v.isEmpty() ? auto : null, v, true};
        }).whenComplete((r, ex) -> server.execute(() -> {
            if (ex != null || r == null) {
                tell(p, Component.translatable("tcgshop.ptcg.no_deck").withStyle(ChatFormatting.RED));
                cb.accept(null);
                return;
            }
            @SuppressWarnings("unchecked") List<String> deck = (List<String>) r[0];
            String why = (String) r[1];
            if (deck == null) {
                tell(p, Component.translatable("tcgshop.ptcg.deck_invalid", reason(why)).withStyle(ChatFormatting.RED));
                tell(p, Component.translatable("tcgshop.ptcg.deck_fix_hint").withStyle(ChatFormatting.GRAY));
                cb.accept(null);
                return;
            }
            if ((Boolean) r[2]) dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.ptcg.using_auto_deck").withStyle(ChatFormatting.GRAY));
            cb.accept(deck);
        }));
    }

    /** Readable text of the reason a deck is invalid. */
    public static Component reason(String why) {
        if (why == null || why.isEmpty()) return Component.empty();
        String[] parts = why.split(":", 2);
        return Component.translatable("tcgshop.ptcg.deck_err." + parts[0], parts.length > 1 ? parts[1] : "");
    }

    // ------------------------------------------------------------------ actions

    public static void action(ServerPlayer p, String json) {
        Match m = BY_PLAYER.get(p.getUUID());
        if (m == null || !m.started || m.over) return;
        int seat = m.seat(p.getUUID());
        if (seat < 0) return;
        JsonObject o;
        try { o = JsonParser.parseString(json).getAsJsonObject(); } catch (Exception ex) { return; }
        m.timeouts[seat] = 0;
        if ("suggest".equals(o.has("k") ? o.get("k").getAsString() : "")) { suggest(m, seat); return; }
        run(m, seat, o, p);
    }

    private static void suggest(Match m, int seat) {
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> PtcgEngine.str(api, "suggest", m.id, clientId(seat))).whenComplete((s, ex) -> server.execute(() -> {
            m.pending--;
            m.suggestion[seat] = ex != null || s == null || s.isEmpty() ? "none" : s;
            sendViews(m, false);
            m.suggestion[seat] = "";
        }));
    }

    private static void run(Match m, int seat, JsonObject o, @Nullable ServerPlayer p) {
        int cid = clientId(seat);
        String kind = o.has("k") ? o.get("k").getAsString() : "";
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> switch (kind) {
            case "act" -> PtcgEngine.str(api, "act", m.id, cid, o.get("a").toString());
            case "resolve" -> PtcgEngine.str(api, "resolve", m.id, cid, o.get("id").getAsInt(), o.get("r").toString());
            case "auto" -> PtcgEngine.str(api, "auto", m.id, cid);
            default -> "UNKNOWN_ACTION";
        }).whenComplete((err, ex) -> server.execute(() -> {
            m.pending--;
            if (p != null && (ex != null || (err != null && !err.isEmpty()))) {
                JsonObject v = m.views[seat];
                if (v != null) v.addProperty("error", ex != null ? "ERROR" : err);
                sendViews(m, false);
                if (v != null) v.remove("error");
            }
            m.lastChange = m.world.getGameTime();
            refresh(m, false);
        }));
    }

    private static void concede(Match m, UUID u) {
        if (m.over || !m.started) { remove(m); return; }
        int seat = m.seat(u);
        if (seat < 0) return;
        JsonObject o = new JsonObject();
        o.addProperty("k", "act");
        JsonObject a = new JsonObject();
        a.addProperty("t", "concede");
        o.add("a", a);
        run(m, seat, o, null);
    }

    // ------------------------------------------------------------------ views

    private static void refresh(Match m, boolean open) {
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> new String[]{PtcgEngine.str(api, "view", m.id, 1), PtcgEngine.str(api, "view", m.id, 2)})
                .whenComplete((v, ex) -> server.execute(() -> {
                    m.pending--;
                    if (ex != null || v == null) return;
                    for (int i = 0; i < 2; i++) {
                        try { m.views[i] = JsonParser.parseString(v[i]).getAsJsonObject(); } catch (Exception ignored) {}
                        stripPrizeNames(m, i);
                    }
                    checkOver(m);
                    updateTable(m);
                    sendViews(m, open);
                }));
    }

    /** The house's coin according to its level. */
    private static final String[] BOT_COINS = {"copper", "silver", "ultra", "master", "obsidian"};

    private static void sendViews(Match m, boolean open) {
        MinecraftServer server = m.world.getServer();
        for (int i = 0; i < 2; i++) {
            if (m.players[i] == null || m.views[i] == null) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(m.players[i]);
            if (p == null || !Net.INSTANCE.canSend(p, PtcgPayloads.View.ID)) continue;
            JsonObject v = m.views[i];
            v.addProperty("ranked", m.ranked());
            v.addProperty("mode", m.mode.name().toLowerCase());
            v.addProperty("level", m.level);
            v.addProperty("ai", m.ai());
            v.addProperty("idle", IDLE_SECONDS);
            v.addProperty("idleLeft", Math.max(0, IDLE_SECONDS - (int) ((m.world.getGameTime() - m.lastChange) / 20)));
            v.addProperty("ratingDelta", m.over && m.ranked() ? (winnerSeat(m) == i ? Math.abs(m.ratingDelta) : -Math.abs(m.ratingDelta)) : 0);
            if (m.mode == Mode.RANKED_AI && m.over) v.addProperty("ratingDelta", m.ratingDelta);
            v.addProperty("suggest", m.suggestion[i]);
            v.add("gMe", m.gradedCards[i]);
            v.addProperty("penalty", m.penalty[i]);
            v.add("gOpp", m.gradedCards[1 - i]);
            v.addProperty("reward", m.over && winnerSeat(m) == 0 && m.ai() ? (m.shownReward >= 0 ? m.shownReward : m.housePrize)
                    : m.over && !m.ai() && winnerSeat(m) == i ? m.houseBonus : 0); // 1.3: PvP house bonus
            v.addProperty("doubleUp", m.doubleOpen && m.over && i == 0 && m.ai()); // 1.5: keep or double the reward
            v.addProperty("debugWin", DEBUG_WIN); // 1.5 (TEST ONLY)
            v.addProperty("coinMe", dev.tcgshop.duel.Cosmetics.coinOf(p));
            v.addProperty("board", dev.tcgshop.duel.Cosmetics.boardOf(p));
            ServerPlayer op = m.players[1 - i] == null ? null : server.getPlayerList().getPlayer(m.players[1 - i]);
            v.addProperty("coinOpp", op != null ? dev.tcgshop.duel.Cosmetics.coinOf(op) : BOT_COINS[Math.floorMod(m.level, BOT_COINS.length)]);
            Net.INSTANCE.send(p, new PtcgPayloads.View(v.toString(), open));
        }
    }

    private static int winnerSeat(Match m) {
        JsonObject v = m.views[0];
        if (v == null) return -1;
        int w = v.get("winner").getAsInt();
        return w == 0 || w == 1 ? w : -1;
    }

    private static void checkOver(Match m) {
        if (m.over || m.views[0] == null) return;
        int phase = m.views[0].get("phase").getAsInt(), w = m.views[0].get("winner").getAsInt();
        if (phase != 7 && w == -1) return;
        m.over = true;
        m.endedAt = m.world.getGameTime();
        MinecraftServer server = m.world.getServer();
        League lg = League.get(server);
        int ws = w == 0 || w == 1 ? w : -1;
        boolean hooked = m.hook != null || m.pvpHook != null; // 1.3 (C5): for the match listeners
        if (ws >= 0) {
            int ls = 1 - ws;
            ServerPlayer wp = m.players[ws] == null ? null : server.getPlayerList().getPlayer(m.players[ws]);
            if (!m.ai()) {
                if (m.ranked()) {
                    m.ratingDelta = lg.record(m.players[ws], m.names[ws], m.players[ls], m.names[ls]);
                    if (wp != null) CardAdvancements.grant(wp, "duel_ranked_win");
                    penalize(server.getPlayerList().getPlayer(m.players[ls]), PVP_PENALTY, m, ls);
                    if (m.pvpHook == null) payHouseBonus(server, lg, m, ws, wp);
                }
                if (m.ante && ws >= 0) startCardGrab(server, m, ws, ls); // 1.5: ante agreed, the winner takes a card
            } else {
                boolean humanWon = ws == 0;
                ServerPlayer hp = server.getPlayerList().getPlayer(m.players[0]);
                if (m.mode == Mode.RANKED_AI) m.ratingDelta = lg.recordVsAi(m.players[0], m.names[0], m.level, humanWon);
                else if (humanWon) { lg.entry(m.players[0], m.names[0]).aiWins++; lg.setDirty(); }
                if (!humanWon && m.mode == Mode.RANKED_AI) penalize(hp, LEVEL_PENALTY[m.level], m, 0);
                if (!humanWon && m.table == null) sellForAiLoss(hp, m); // 1.5: hard sells 1 card, champion as many as the AI's sides
                if (humanWon && hp != null) {
                    // a hooked NPC match (Wandering Duelist) pays its own stakes; a table match against the AI is free (1.5): no prize
                    if (m.hook == null && m.table == null) payHousePrize(lg, m, hp);
                    if (m.hook == null && m.table == null && m.level == 3) doubleSides(hp, m); // 1.5: champion doubles the remaining sides
                    if (m.duelist) offerSidePick(hp, m); // 1.5 card duelist: a win lets the player copy one remaining side card
                    CardAdvancements.grant(hp, "duel_house_win");
                    if (m.mode == Mode.RANKED_AI) CardAdvancements.grant(hp, "duel_ranked_win");
                }
            }
            for (UUID u : m.players) {
                ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                if (pl == null) continue;
                int rating = lg.entry(u, pl.getName().getString()).rating;
                if (rating >= League.RANK_AT[3]) CardAdvancements.grant(pl, "duel_gold");
                if (rating >= League.RANK_AT[5]) CardAdvancements.grant(pl, "duel_master");
            }
            if (wp != null) {
                CardAdvancements.grant(wp, "duel_win");
                wp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1f);
            }
            if (m.table != null)
                for (ServerPlayer o : m.world.getPlayers(o -> o.distanceToSqr(m.table.getCenter()) < 24 * 24))
                    tell(o, Component.translatable("tcgshop.ptcg.result", m.names[ws], m.names[ls]).withStyle(ChatFormatting.GOLD));
        }
        for (int seat = 0; seat < 2; seat++) {
            UUID u = m.players[seat];
            ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
            if (pl == null) continue;
            CardAdvancements.grant(pl, "duel_play");
            lg.entry(u, pl.getName().getString()).finished(ws == seat, m.ranked());
            lg.setDirty();
            dev.tcgshop.duel.Cosmetics.check(pl);
        }
        if (m.hook != null) { // 1.0 beta 3: the Wandering Duelist settles its stakes
            NpcMatchHook h = m.hook;
            m.hook = null;
            fireHook(h, m.players[0], ws == 0 ? 1 : ws == 1 ? 0 : -1);
        }
        if (m.pvpHook != null) { // 1.2: tournament match between two players
            PvpMatchHook h = m.pvpHook;
            m.pvpHook = null;
            firePvp(h, ws >= 0 ? m.players[ws] : null, ws >= 0 ? 1 : -1);
        }
        fireListeners(m, ws, hooked); // 1.3 (C5): official leagues, sponsored PvP
    }

    /** 1.5: the AI's remaining side cards (its "prizes" in the view), 0 if unknown. */
    /**
     * 1.5: the side cards' identities are secret. The seat's own names are kept on the server (for the champion's
     * double) and removed from the view, so no client ever sees a side card's name.
     */
    private static void stripPrizeNames(Match m, int seat) {
        JsonObject v = m.views[seat];
        if (v == null) return;
        List<String> mine = new ArrayList<>();
        for (String key : new String[]{"me", "opp"}) {
            if (!v.has(key) || !v.get(key).isJsonObject()) continue;
            JsonObject side = v.getAsJsonObject(key);
            if (key.equals("me") && side.has("prizeNames") && side.get("prizeNames").isJsonArray()) {
                for (var e : side.getAsJsonArray("prizeNames")) mine.add(e.getAsString());
            }
            side.remove("prizeNames");
        }
        m.myPrizeNames.set(seat, mine);
    }

    /** 1.5: champion win: each remaining side card (not an energy) is added to the player once more. */
    private static void doubleSides(ServerPlayer hp, Match m) {
        List<ItemStack> extra = new ArrayList<>();
        for (String engine : m.myPrizeNames.get(0)) {
            String lib = PtcgCards.libraryIdFor(engine);
            if (lib == null || PtcgCards.isBasicEnergy(lib)) continue;
            extra.add(dev.tcgshop.collection.BinderSlots.stackFor(lib, 1));
        }
        if (extra.isEmpty()) return;
        if (!dev.tcgshop.collection.CollectionService.store(hp, extra)) {
            for (ItemStack st : extra) dev.tcgshop.collection.CollectionService.giveToInventory(hp, st);
        }
        tell(hp, Component.translatable("tcgshop.ptcg.sides_doubled", extra.size()).withStyle(ChatFormatting.GOLD));
    }

    // ------------------------------------------------------------------ rules before a match (1.5)

    private static Component tr(String key, Object... args) { return Component.translatable(key, args); }

    private static String fmt(long cd) { return PriceService.format(cd); }

    /** The rules of a house match: what happens on a win and on a loss (current spec, this server's amounts). */
    private static List<String> rulesAi(boolean ranked, int level) {
        int lv = Math.max(0, Math.min(3, level));
        List<String> out = new ArrayList<>();
        if (ranked) out.add(tr("tcgshop.rule.fee", fmt(LEAGUE_FEE)).getString());
        else out.add(LEVEL_FEE[lv] > 0 ? tr("tcgshop.rule.fee", fmt(LEVEL_FEE[lv])).getString() : tr("tcgshop.rule.no_fee").getString());
        if (LEVEL_REWARD[lv] > 0) out.add(tr("tcgshop.rule.win_reward", fmt(LEVEL_REWARD[lv]), HOUSE_PRIZE_DAILY, REWARD_PERIOD_DAYS).getString());
        if (lv >= 2) out.add(tr("tcgshop.rule.win_double").getString());
        if (lv == 3) out.add(tr("tcgshop.rule.win_sides").getString());
        if (lv == 2) out.add(tr("tcgshop.rule.lose_hard").getString());
        if (lv == 3) out.add(tr("tcgshop.rule.lose_champ").getString());
        if (ranked) out.add(tr("tcgshop.rule.lose_penalty", fmt(LEVEL_PENALTY[lv])).getString());
        if (!ranked && lv < 2) out.add(tr("tcgshop.rule.lose_nothing").getString());
        return out;
    }

    /** The rules of a league player-vs-player match (the queue). */
    private static List<String> rulesQueue() {
        return List.of(
                tr("tcgshop.rule.queue_fee", fmt(LEAGUE_FEE)).getString(),
                tr("tcgshop.rule.pvp_win", fmt(PVP_HOUSE_BONUS), PVP_HOUSE_BONUS_DAILY, REWARD_PERIOD_DAYS).getString(),
                tr("tcgshop.rule.pvp_lose", fmt(PVP_PENALTY)).getString());
    }

    /** token -> {player UUID, start action}: a match waiting for the player's accept on the rules screen. */
    private static final Map<Integer, Object[]> PENDING_RULES = new HashMap<>();
    private static int ruleToken;

    /** Shows the rules first when something is at stake; the start runs only when the player accepts. */
    private static void rulesThen(ServerPlayer p, List<String> lines, Runnable start) {
        if (lines.isEmpty() || !Net.INSTANCE.canSend(p, dev.tcgshop.network.RulesPayload.ID)) { start.run(); return; }
        int token = ++ruleToken;
        PENDING_RULES.put(token, new Object[]{p.getUUID(), start});
        Net.INSTANCE.send(p, new dev.tcgshop.network.RulesPayload(token, lines));
    }

    public static void answerRules(ServerPlayer p, int token, boolean accept) {
        Object[] e = PENDING_RULES.remove(token);
        if (e == null || !p.getUUID().equals(e[0])) return;
        if (accept) ((Runnable) e[1]).run();
    }

    private static int aiSidesLeft(Match m) {
        JsonObject v = m.views[0];
        if (v == null || !v.has("opp") || !v.get("opp").isJsonObject()) return 0;
        JsonObject o = v.getAsJsonObject("opp");
        return o.has("prizes") ? o.get("prizes").getAsInt() : 0;
    }

    /**
     * 1.5: after losing to the AI: hard sells 1 card, champion sells as many as the AI has side cards left. Only
     * non-energy cards of the deck that was played, taken from the carried General Binder, at 25 % of their price.
     * If there are fewer, it sells what there is. Nothing is sold at table matches (free, no stakes).
     */
    private static void sellForAiLoss(ServerPlayer hp, Match m) {
        int count = m.level == 2 ? 1 : m.level == 3 ? aiSidesLeft(m) : 0;
        if (hp == null || count <= 0 || m.seatDecks.get(0).isEmpty() || !CobbleDollarsBridge.isAvailable()) return;
        java.util.Map<String, Integer> have = dev.tcgshop.collection.CollectionService.carriedPlainCounts(hp);
        List<String> candidates = new ArrayList<>(); // library ids, one per copy that is in the deck
        for (String engine : m.seatDecks.get(0)) {
            for (var e : have.entrySet()) {
                if (PtcgCards.isBasicEnergy(e.getKey()) || !engine.equals(PtcgCards.engineName(e.getKey()))) continue;
                if (candidates.stream().filter(e.getKey()::equals).count() < e.getValue()) { candidates.add(e.getKey()); break; }
            }
        }
        java.util.Collections.shuffle(candidates, new java.util.Random());
        long money = 0;
        int sold = 0;
        for (String id : candidates) {
            if (sold >= count) break;
            ItemStack card = dev.tcgshop.collection.CollectionService.takeOneForDisplay(hp, id);
            if (card.isEmpty()) continue;
            long part = PriceService.priceCd(card) / 4; // 25 %
            CobbleDollarsBridge.add(hp, part);
            money += part;
            sold++;
        }
        if (sold > 0) tell(hp, Component.translatable("tcgshop.ptcg.sold_for_loss", sold, PriceService.format(money)).withStyle(ChatFormatting.GOLD));
    }

    /**
     * 1.3: the level's prize for beating the house (friendly or League vs the AI), for at most HOUSE_PRIZE_DAILY wins
     * per player and real day (0 = no limit; counted in the League save). Later wins pay nothing and say so.
     */
    private static void payHousePrize(League lg, Match m, ServerPlayer hp) {
        League.Entry e = lg.entry(m.players[0], m.names[0]);
        long day = rewardPeriod(hp);
        if (e.prizeDay != day) { e.prizeDay = day; e.prizePaid = 0; lg.setDirty(); }
        if (HOUSE_PRIZE_DAILY > 0 && e.prizePaid >= HOUSE_PRIZE_DAILY) {
            tell(hp, Component.translatable("tcgshop.duel.reward_limit", HOUSE_PRIZE_DAILY).withStyle(ChatFormatting.GRAY));
            return;
        }
        long reward = LEVEL_REWARD[m.level];
        if (reward <= 0) return;
        e.prizePaid++;
        lg.setDirty();
        m.housePrize = reward;
        CobbleDollarsBridge.add(hp, reward);
        if (m.level >= 2) m.doubleOpen = true; // 1.5: hard and champion may double the reward
        tell(hp, Component.translatable("tcgshop.duel.reward", PriceService.format(reward)).withStyle(ChatFormatting.GOLD));
    }

    /**
     * 1.3 (C1): the house pays PVP_HOUSE_BONUS to the winner of a League match between two players. Anti-farming: at most
     * PVP_HOUSE_BONUS_DAILY paid wins per player and real day (UTC), at most PVP_HOUSE_BONUS_PER_OPPONENT of them against
     * the same opponent, and only when the match reached PVP_HOUSE_BONUS_MIN_TURNS turns and lasted
     * PVP_HOUSE_BONUS_MIN_MINUTES real minutes (so an instant concede pays nothing). Counted in the League save; needs
     * the winner online.
     */
    private static void payHouseBonus(MinecraftServer server, League lg, Match m, int ws, @Nullable ServerPlayer wp) {
        if (wp == null || PVP_HOUSE_BONUS <= 0 || PVP_HOUSE_BONUS_DAILY <= 0 || !CobbleDollarsBridge.isAvailable()) return;
        League.Entry e = lg.entry(m.players[ws], m.names[ws]);
        UUID opp = m.players[1 - ws];
        long day = rewardPeriod(wp);
        if (e.bonusDay != day) { e.bonusDay = day; e.bonusWins = 0; e.bonusOpponents.clear(); lg.setDirty(); }
        if (e.bonusWins >= PVP_HOUSE_BONUS_DAILY) {
            tell(wp, Component.translatable("tcgshop.duel.pvp_bonus.limit", PVP_HOUSE_BONUS_DAILY).withStyle(ChatFormatting.GRAY));
            return;
        }
        int vsOpp = 0;
        for (UUID o : e.bonusOpponents) if (o.equals(opp)) vsOpp++;
        if (vsOpp >= PVP_HOUSE_BONUS_PER_OPPONENT) {
            tell(wp, Component.translatable("tcgshop.duel.pvp_bonus.same_opponent", PVP_HOUSE_BONUS_PER_OPPONENT).withStyle(ChatFormatting.GRAY));
            return;
        }
        int turns = m.views[0] != null && m.views[0].has("turn") ? m.views[0].get("turn").getAsInt() : 0;
        long minutes = m.startedMs > 0 ? (System.currentTimeMillis() - m.startedMs) / 60_000L : 0;
        if (turns < PVP_HOUSE_BONUS_MIN_TURNS || minutes < PVP_HOUSE_BONUS_MIN_MINUTES) {
            tell(wp, Component.translatable("tcgshop.duel.pvp_bonus.short", PVP_HOUSE_BONUS_MIN_TURNS, PVP_HOUSE_BONUS_MIN_MINUTES)
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        e.bonusWins++;
        if (opp != null) e.bonusOpponents.add(opp);
        lg.setDirty();
        m.houseBonus = PVP_HOUSE_BONUS;
        CobbleDollarsBridge.add(wp, PVP_HOUSE_BONUS);
        tell(wp, Component.translatable("tcgshop.duel.pvp_bonus", PriceService.format(PVP_HOUSE_BONUS),
                e.bonusWins, PVP_HOUSE_BONUS_DAILY).withStyle(ChatFormatting.GOLD));
    }

    /** Competitive loss: you lose a bit of money (never more than you have). */
    private static void penalize(@Nullable ServerPlayer pl, long amount, Match m, int seat) {
        if (pl == null || !CobbleDollarsBridge.isAvailable()) return;
        long take = Math.min(amount, Math.max(0, CobbleDollarsBridge.getBalance(pl)));
        if (take <= 0) return;
        CobbleDollarsBridge.add(pl, -take);
        m.penalty[seat] = take;
        tell(pl, Component.translatable("tcgshop.ptcg.penalty", PriceService.format(take)).withStyle(ChatFormatting.RED));
    }

    /** Cards in play (Active + 3 Bench on each side) are shown on the table. */
    private static void updateTable(Match m) {
        if (m.table == null || !(m.world.getBlockEntity(m.table) instanceof DecorBlocks.DecorEntity be) || m.views[0] == null) return;
        be.board.clear();
        for (String side : new String[]{"me", "opp"}) {
            JsonObject pl = m.views[0].has(side) && m.views[0].get(side).isJsonObject() ? m.views[0].getAsJsonObject(side) : null;
            be.board.add(itemFor(pl == null ? null : pl.get("active")));
            JsonArray bench = pl == null ? new JsonArray() : pl.getAsJsonArray("bench");
            for (int i = 0; i < 3; i++) be.board.add(itemFor(i < bench.size() ? bench.get(i) : null));
        }
        be.setChanged();
        m.world.sendBlockUpdated(m.table, be.getBlockState(), be.getBlockState(), 3);
    }

    private static String itemFor(@Nullable JsonElement mon) {
        if (mon == null || !mon.isJsonObject()) return "";
        String id = PtcgCards.itemId(mon.getAsJsonObject().get("f").getAsString());
        return id == null ? "" : id;
    }

    private static void remove(Match m) {
        if (m.hook != null) { // removed without a result (start failed or aborted)
            NpcMatchHook h = m.hook;
            m.hook = null;
            fireHook(h, m.players[0], m.started ? -1 : -2);
        }
        if (m.pvpHook != null) {
            PvpMatchHook h = m.pvpHook;
            m.pvpHook = null;
            firePvp(h, null, m.started ? -1 : -2);
        }
        MATCHES.remove(m.id);
        for (UUID u : m.players) if (u != null) BY_PLAYER.remove(u, m);
        if (m.table != null && m.world.getBlockEntity(m.table) instanceof DecorBlocks.DecorEntity be) {
            be.board.clear();
            be.setChanged();
            m.world.sendBlockUpdated(m.table, be.getBlockState(), be.getBlockState(), 3);
        }
        PtcgEngine.call(api -> { api.run("dispose", m.id); return true; });
    }

    // ------------------------------------------------------------------ loop

    private static void tick(MinecraftServer server) {
        expireAgreements(server); // 1.5
        // phone league queue
        if (QUEUE.size() >= 2 && server.getTickCount() % 20 == 0) {
            ServerPlayer a = server.getPlayerList().getPlayer(QUEUE.get(0)), b = server.getPlayerList().getPlayer(QUEUE.get(1));
            QUEUE.remove(0);
            QUEUE.remove(0);
            if (a != null && b != null) {
                tell(a, Component.translatable("tcgshop.ptcg.match_found", b.getDisplayName()).withStyle(ChatFormatting.GREEN));
                tell(b, Component.translatable("tcgshop.ptcg.match_found", a.getDisplayName()).withStyle(ChatFormatting.GREEN));
                startPvp(a, b, null, Mode.QUEUE_PVP);
            }
        }
        if (MATCHES.isEmpty()) {
            if (server.getTickCount() % 200 == 0) PtcgEngine.unloadIfIdle(); // 1.4.0 (O, B6): free an idle GraalJS engine
            return;
        }
        for (Match m : new ArrayList<>(MATCHES.values())) {
            long now = m.world.getGameTime();
            if (!m.started) continue;
            if (m.over) {
                if ((m.quit || now - m.endedAt > 300) && m.pending == 0) remove(m);
                continue;
            }
            if (m.table != null && !m.world.getBlockState(m.table).is(TcgBlocks.PLAY_TABLE)) {
                for (UUID u : m.players) if (u != null) concede(m, u);
                continue;
            }
            if (now % 20 == 0) {
                for (int i = 0; i < 2; i++) {
                    if (m.players[i] == null) continue;
                    ServerPlayer p = server.getPlayerList().getPlayer(m.players[i]);
                    boolean far = m.table != null && (p == null || p.serverLevel() != m.world || p.distanceToSqr(m.table.getCenter()) > 20 * 20);
                    if (p == null || far) {
                        concede(m, m.players[i]);
                        break;
                    }
                }
            }
            if (m.pending > 0) continue;
            if (m.ai() && m.botNext == 0) m.botNext = now + BOT_FIRST_DELAY; // lets the intro and the coin flip be seen
            if (m.ai() && now >= m.botNext) {
                m.pending++;
                m.botNext = now + 10;
                PtcgEngine.call(api -> PtcgEngine.bool(api, "botStep", m.id)).whenComplete((acted, ex) -> server.execute(() -> {
                    m.pending--;
                    if (Boolean.TRUE.equals(acted)) {
                        m.lastChange = m.world.getGameTime();
                        m.botNext = m.world.getGameTime() + BOT_STEP_DELAY;
                        refresh(m, false);
                    }
                }));
                continue;
            }
            if (now - m.lastChange > IDLE_SECONDS * 20L) {
                for (int i = 0; i < 2; i++) {
                    JsonObject v = m.views[i];
                    if (m.players[i] == null || v == null) continue;
                    boolean prompt = v.has("prompt") && v.get("prompt").isJsonObject();
                    boolean turn = v.get("myTurn").getAsBoolean() && !(v.has("waiting") && v.get("waiting").getAsBoolean());
                    if (!prompt && !turn) continue;
                    m.timeouts[i]++;
                    if (m.timeouts[i] >= 3) { concede(m, m.players[i]); break; }
                    JsonObject o = new JsonObject();
                    if (prompt) o.addProperty("k", "auto");
                    else {
                        o.addProperty("k", "act");
                        JsonObject a = new JsonObject();
                        a.addProperty("t", "pass");
                        o.add("a", a);
                    }
                    run(m, i, o, null);
                    break;
                }
                m.lastChange = now;
            } else if (now % 100 == 0) sendViews(m, false); // refreshes the idle timer
        }
    }

    // ------------------------------------------------------------------ challenges (Cobblemon wheel / /tcgduel)

    /** Challenges another player to a friendly real-TCG match (no league points). */
    public static void challenge(ServerPlayer from, @Nullable ServerPlayer to) {
        if (to == null || to == from) return;
        if (BY_PLAYER.containsKey(from.getUUID())) { dev.tcgshop.phone.PhoneMessages.notice(from, Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED)); return; }
        if (BY_PLAYER.containsKey(to.getUUID())) { dev.tcgshop.phone.PhoneMessages.notice(from, Component.translatable("tcgshop.ptcg.challenge.busy", to.getDisplayName()).withStyle(ChatFormatting.RED)); return; }
        if (!engineReady(from)) return;
        deckFor(from, deck -> {
            if (deck == null) return;
            CHALLENGES.put(to.getUUID(), new Object[]{from.getUUID(), from.getServer().getTickCount() + 20 * 60});
            tell(from, Component.translatable("tcgshop.ptcg.challenge.sent", to.getDisplayName()).withStyle(ChatFormatting.AQUA));
            Component accept = Component.translatable("tcgshop.ptcg.challenge.accept").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tcgduel accept"))
                    .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.ptcg.challenge.accept_hint"))));
            Component decline = Component.translatable("tcgshop.ptcg.challenge.decline").withStyle(s -> s.withColor(ChatFormatting.RED)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tcgduel decline")));
            tell(to, Component.translatable("tcgshop.ptcg.challenge.received", from.getDisplayName()).withStyle(ChatFormatting.GOLD));
            tell(to, Component.literal("   ").append(accept).append(Component.literal("   ")).append(decline));
            to.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
        });
    }

    public static void answerChallenge(ServerPlayer to, boolean accept) {
        Object[] c = CHALLENGES.remove(to.getUUID());
        ServerPlayer from = c == null ? null : to.getServer().getPlayerList().getPlayer((UUID) c[0]);
        if (c == null || from == null || to.getServer().getTickCount() > (Integer) c[1]) {
            dev.tcgshop.phone.PhoneMessages.notice(to, Component.translatable("tcgshop.ptcg.challenge.none").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (!accept) {
            tell(from, Component.translatable("tcgshop.ptcg.challenge.declined", to.getDisplayName()).withStyle(ChatFormatting.GRAY));
            dev.tcgshop.phone.PhoneMessages.notice(to, Component.translatable("tcgshop.ptcg.challenge.you_declined").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (!engineReady(to)) return;
        tell(from, Component.translatable("tcgshop.ptcg.challenge.accepted", to.getDisplayName()).withStyle(ChatFormatting.GREEN));
        startPvp(from, to, null, Mode.CHALLENGE);
    }

    // ------------------------------------------------------------------ league (phone)

    public static void league(ServerPlayer p, String json) {
        JsonObject o;
        try { o = JsonParser.parseString(json).getAsJsonObject(); } catch (Exception ex) { return; }
        String a = o.has("a") ? o.get("a").getAsString() : "sync";
        PtcgCards.loadBrief(); // the engine loads the first time someone opens the League or a table
        switch (a) {
            case "double_up", "keep_reward" -> { // 1.5: keep the reward, or double it on a coin toss (heads: doubled, tails: 0)
                Match mine = BY_PLAYER.get(p.getUUID());
                if (mine == null || !mine.over || !mine.doubleOpen || mine.pending > 0) return;
                mine.doubleOpen = false;
                if (a.equals("double_up")) {
                    long stake = mine.housePrize;
                    boolean heads = java.util.concurrent.ThreadLocalRandom.current().nextBoolean();
                    if (heads) {
                        CobbleDollarsBridge.add(p, stake);
                        tell(p, Component.translatable("tcgshop.ptcg.double_heads", PriceService.format(stake)).withStyle(ChatFormatting.GOLD));
                    } else {
                        long take = Math.min(stake, Math.max(0, CobbleDollarsBridge.getBalance(p)));
                        CobbleDollarsBridge.add(p, -take);
                        tell(p, Component.translatable("tcgshop.ptcg.double_tails", PriceService.format(take)).withStyle(ChatFormatting.RED));
                    }
                }
                sendViews(mine, false);
            }
            case "debug_win" -> { // 1.5 (TEST ONLY): the opponent concedes, so this player wins the running match
                Match mine = BY_PLAYER.get(p.getUUID());
                if (!DEBUG_WIN || mine == null || mine.over || !mine.started) return;
                int seat = mine.seat(p.getUUID());
                if (seat < 0) return;
                JsonObject co = new JsonObject();
                co.addProperty("k", "act");
                JsonObject act = new JsonObject();
                act.addProperty("t", "concede");
                co.add("a", act);
                run(mine, 1 - seat, co, null);
            }
            case "quit" -> { // 1.5: gives up (or quits mid-match): a loss, and the match is cleared so it cannot be resumed
                Match mine = BY_PLAYER.get(p.getUUID());
                if (mine == null) return;
                mine.quit = true;
                if (mine.over) { if (mine.pending == 0) remove(mine); }
                else concede(mine, p.getUUID());
            }
            case "play" -> {
                Match mine = BY_PLAYER.get(p.getUUID());
                if (mine != null && mine.over && mine.pending == 0) { remove(mine); mine = null; } // rematch
                if (mine != null) { sendViews(mine, true); return; }
                if (!engineReady(p)) return;
                String mode = o.has("mode") ? o.get("mode").getAsString() : "casual";
                int level = o.has("level") ? o.get("level").getAsInt() : 1;
                switch (mode) {
                    case "ranked_ai" -> {
                        int r = League.get(p.getServer()).entry(p.getUUID(), p.getName().getString()).rating;
                        if (!League.aiLevelAllowed(r, level)) {
                            tell(p, Component.translatable("tcgshop.league.level_locked",
                                    Component.translatable("tcgshop.ptcg.ui.level." + Math.max(0, Math.min(3, level))),
                                    Component.translatable("tcgshop.league.rank." + League.rank(r))).withStyle(ChatFormatting.RED));
                            return;
                        }
                        rulesThen(p, rulesAi(true, level), () -> startPaid(p, LEAGUE_FEE, () -> startAi(p, null, Mode.RANKED_AI, level)));
                    }
                    case "queue" -> deckFor(p, deck -> {
                        if (deck == null) return;
                        Runnable join = () -> {
                            if (!QUEUE.contains(p.getUUID()) && payFee(p, LEAGUE_FEE)) QUEUE.add(p.getUUID());
                            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.ptcg.queue_joined", QUEUE.size()).withStyle(ChatFormatting.AQUA));
                            leagueSync(p, "QUEUED", null);
                        };
                        if (QUEUE.contains(p.getUUID())) join.run(); else rulesThen(p, rulesQueue(), join);
                    });
                    case "cancel_queue" -> {
                        if (QUEUE.remove(p.getUUID())) CobbleDollarsBridge.add(p, LEAGUE_FEE); // 1.5: the fee comes back
                        leagueSync(p, "UNQUEUED", null);
                    }
                    default -> rulesThen(p, rulesAi(false, level), () -> startPaid(p, LEVEL_FEE[Math.max(0, Math.min(3, level))], () -> startAi(p, null, Mode.CASUAL_AI, level)));
                }
                return;
            }
            case "cosmetic" -> {
                String kind = o.has("kind") ? o.get("kind").getAsString() : "", id = o.has("id") ? o.get("id").getAsString() : "";
                if (dev.tcgshop.duel.Cosmetics.equip(p, kind, id))
                    p.playNotifySound(SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
                leagueSync(p, "sync", null);
            }
            case "challenge" -> {
                try {
                    challenge(p, p.getServer().getPlayerList().getPlayer(UUID.fromString(o.get("target").getAsString())));
                } catch (Exception ignored) {}
            }
            case "deck_new", "deck_copy", "deck_delete", "deck_rename", "deck_active" -> deckAction(p, a, o);
            default -> leagueSync(p, a, o.has("deck") ? o.getAsJsonArray("deck") : null);
        }
    }

    /**
     * Saved decks (DeckStore): create, copy, delete, rename, choose the active one. The league editor always shows the
     * active saved deck, so the chosen deck's cards are loaded into it.
     */
    private static void deckAction(ServerPlayer p, String a, JsonObject o) {
        MinecraftServer server = p.getServer();
        UUID owner = p.getUUID();
        String deckId = o.has("id") ? o.get("id").getAsString() : "";
        String name = o.has("name") ? o.get("name").getAsString().trim() : "";
        switch (a) {
            case "deck_new" -> {
                if (name.isEmpty()) name = "Deck " + (DeckStore.of(server, owner).list.size() + 1);
                DeckStore.Deck d = DeckStore.create(server, owner, name);
                if (d != null) DeckStore.setActive(server, owner, d.id);
            }
            case "deck_copy" -> {
                DeckStore.Deck d = DeckStore.copy(server, owner, deckId);
                if (d != null) DeckStore.setActive(server, owner, d.id);
            }
            case "deck_delete" -> DeckStore.delete(server, owner, deckId);
            case "deck_rename" -> DeckStore.rename(server, owner, deckId, name);
            case "deck_active" -> DeckStore.setActive(server, owner, deckId);
            default -> { }
        }
        League lg = League.get(server);
        League.Entry e = lg.entry(owner, p.getName().getString());
        e.deck.clear();
        e.deck.addAll(DeckStore.activeCards(server, owner));
        lg.setDirty();
        leagueSync(p, "sync", null);
    }

    private static void leagueSync(ServerPlayer p, String a, @Nullable JsonArray deckArr) {
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        Map<String, Integer> pool = pool(p);
        Map<String, int[]> gradedPool = graded(p);
        MinecraftServer server = p.getServer();
        List<String> wanted = new ArrayList<>();
        if (deckArr != null) for (JsonElement el : deckArr) wanted.add(el.getAsString());
        PtcgEngine.call(api -> {
            String msg = "";
            List<String> deck = new ArrayList<>(e.deck);
            if (a.equals("save") || a.equals("check")) {
                String own = ownership(wanted, pool);
                String v = own != null ? "NOT_OWNED:" + missingText(wanted, pool) : PtcgEngine.str(api, "validateDeck", GSON.toJson(wanted));
                if (a.equals("check")) return new Object[]{wanted, "CHECK", v};
                if (!v.isEmpty()) msg = v;
                else { deck = wanted; msg = "SAVED"; }
            } else if (a.equals("auto") && !pool.isEmpty()) {
                // with cards already placed in the deck, auto-build fills the rest around them (evolution lines, type, Trainers)
                List<String> seeds = new ArrayList<>();
                Map<String, Integer> left = new HashMap<>(pool);
                for (String f : wanted) {
                    if (PtcgCards.isBasicEnergy(f)) continue;
                    if (left.getOrDefault(f, 0) > 0) { seeds.add(f); left.merge(f, -1, Integer::sum); }
                }
                deck = GSON.fromJson(PtcgEngine.str(api, "buildDeck", GSON.toJson(pool), (int) System.nanoTime(), -1.0, GSON.toJson(seeds)),
                        new TypeToken<List<String>>() {}.getType());
                msg = seeds.isEmpty() ? "AUTO" : "AUTO_SEED";
            } else if (a.equals("clear")) {
                deck = new ArrayList<>();
                msg = "CLEARED";
            } else if (!a.equals("sync")) msg = a;
            String valid = deck.isEmpty() ? "EMPTY" : ownership(deck, pool) != null ? "NOT_OWNED:" + missingText(deck, pool)
                    : PtcgEngine.str(api, "validateDeck", GSON.toJson(deck));
            return new Object[]{deck, msg, valid};
        }).whenComplete((r, ex) -> server.execute(() -> {
            if (ex != null || r == null) {
                dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable(PtcgEngine.failed() ? "tcgshop.ptcg.engine_failed" : "tcgshop.ptcg.loading").withStyle(ChatFormatting.GRAY));
                return;
            }
            @SuppressWarnings("unchecked") List<String> deck = (List<String>) r[0];
            String msg = (String) r[1], valid = (String) r[2];
            boolean check = msg.equals("CHECK");
            if (msg.equals("SAVED") || msg.startsWith("AUTO") || msg.equals("CLEARED")) {
                e.deck.clear();
                e.deck.addAll(deck);
                lg.setDirty();
                DeckStore.setActiveCards(server, p.getUUID(), deck);
            }
            JsonObject out = new JsonObject();
            out.addProperty("rating", e.rating);
            out.addProperty("wins", e.wins);
            out.addProperty("losses", e.losses);
            out.addProperty("aiWins", e.aiWins);
            out.addProperty("msg", msg);
            out.addProperty("valid", valid);
            out.addProperty("check", check);
            out.addProperty("queued", QUEUE.contains(p.getUUID()));
            out.addProperty("queueSize", QUEUE.size());
            out.addProperty("inMatch", BY_PLAYER.containsKey(p.getUUID()));
            out.add("deck", GSON.toJsonTree(check ? e.deck : deck));
            DeckStore.Decks savedDecks = DeckStore.of(server, p.getUUID());
            JsonArray deckList = new JsonArray();
            for (DeckStore.Deck sd : savedDecks.list) {
                JsonObject dj = new JsonObject();
                dj.addProperty("id", sd.id);
                dj.addProperty("name", sd.name);
                int copies = 0;
                for (int c : sd.cards.values()) copies += c;
                dj.addProperty("count", copies);
                dj.addProperty("active", sd.id.equals(savedDecks.active));
                deckList.add(dj);
            }
            out.add("decks", deckList);
            if (check) out.add("checked", GSON.toJsonTree(deck));
            JsonArray levels = new JsonArray();
            for (int i = 0; i < LEVELS.length; i++) {
                JsonObject l = new JsonObject();
                l.addProperty("key", LEVELS[i]);
                l.addProperty("rating", LEVEL_RATING[i]);
                l.addProperty("reward", LEVEL_REWARD[i]);
                l.addProperty("gain", League.AI_WIN[i]);
                l.addProperty("loss", League.AI_LOSS[i]);
                l.addProperty("allowed", League.aiLevelAllowed(e.rating, i));
                levels.add(l);
            }
            out.add("levels", levels);
            JsonArray poolArr = new JsonArray();
            for (var en : pool.entrySet()) {
                JsonObject b = PtcgCards.brief(en.getKey());
                JsonObject c = b == null ? new JsonObject() : b.deepCopy();
                c.addProperty("f", en.getKey());
                c.addProperty("count", Math.min(4, en.getValue()));
                int[] gp = gradedPool.get(en.getKey());
                if (gp != null) { c.addProperty("graded", gp[0]); c.addProperty("grade", gp[1]); }
                String item = PtcgCards.itemId(en.getKey());
                if (item != null) c.addProperty("item", item);
                poolArr.add(c);
            }
            out.add("pool", poolArr);
            JsonArray en = new JsonArray();
            for (JsonObject x : PtcgCards.ENERGIES) en.add(x);
            out.add("energies", en);
            JsonArray top = new JsonArray();
            for (var t : lg.top(10)) {
                JsonObject r1 = new JsonObject();
                r1.addProperty("name", t.getValue().name);
                r1.addProperty("rating", t.getValue().rating);
                r1.addProperty("wins", t.getValue().wins);
                r1.addProperty("losses", t.getValue().losses);
                top.add(r1);
            }
            out.add("top", top);
            dev.tcgshop.duel.Cosmetics.check(p);
            out.add("cos", dev.tcgshop.duel.Cosmetics.json(p));
            if (Net.INSTANCE.canSend(p, PtcgPayloads.League.ID)) Net.INSTANCE.send(p, new PtcgPayloads.League(out.toString()));
        }));
    }
}
