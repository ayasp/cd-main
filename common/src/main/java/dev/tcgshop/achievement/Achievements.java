package dev.tcgshop.achievement;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 実績。達成すると電話のメッセージとして届く:
 *  - 件名: 実績名（advancement.tcgshop.&lt;id&gt;.title）
 *  - 内容: 実績の説明（advancement.tcgshop.&lt;id&gt;.desc）
 *  - 報酬: EconomyConfig.achievementReward（円）。メッセージを開くと付与され、1通につき1回だけ。
 * 達成の記録はワールドの保存データ（tcgshop_achievements.dat）に残るので、同じ実績は二度届かない。
 */
public final class Achievements extends SavedData {
    /** Message kind of an achievement (PhoneMessages.Msg.kind). */
    public static final String KIND = "achievement";

    private static final Factory<Achievements> TYPE = new Factory<>(Achievements::new, Achievements::fromNbt, null);
    /** Player -> ids of the achievements they have. */
    private final Map<UUID, Set<String>> done = new HashMap<>();

    public static Achievements get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_achievements");
    }

    /** 機能: この実績を既に達成しているか。 */
    public static boolean has(ServerPlayer p, String id) {
        Set<String> s = get(p.getServer()).done.get(p.getUUID());
        return s != null && s.contains(id);
    }

    /** 機能: 実績を達成したとき、初回だけメッセージを送る（件名・内容・報酬つき）。 */
    public static void grant(ServerPlayer p, String id) {
        if (p == null || id == null || id.isEmpty()) return;
        MinecraftServer server = p.getServer();
        if (server == null) return;
        Achievements a = get(server);
        if (!a.done.computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(id)) return;
        a.setDirty();
        sendReward(server, p.getUUID(), "advancement.tcgshop." + id + ".title", "advancement.tcgshop." + id + ".desc",
                EconomyConfig.INSTANCE.achievementReward, true, !quietAchievement(id));
    }

    /**
     * 機能: 報酬つきのメッセージを送る（件名 = subjectKey、内容 = bodyKey、開くと reward 円が付与される）。
     * 実績と、ショップのミッションの両方で使う。
     */
    /** 1.5: the pack-opening achievements (pulls, god / semi-god / ruined packs) add their mail without the phone pop-up. */
    static boolean quietAchievement(String id) { return id.startsWith("pull_") || id.endsWith("_pack"); }

    public static void sendReward(MinecraftServer server, UUID to, String subjectKey, String bodyKey, long reward, boolean gold) {
        sendReward(server, to, subjectKey, bodyKey, reward, gold, true);
    }

    public static void sendReward(MinecraftServer server, UUID to, String subjectKey, String bodyKey, long reward, boolean gold, boolean notify) {
        if (server == null || to == null) return;
        CompoundTag extra = new CompoundTag();
        extra.putString("subject", subjectKey);
        extra.putLong("reward", Math.max(0, reward));
        extra.putBoolean("claimed", false);
        PhoneMessages.sendFull(server, to, PhoneMessages.SENDER_SYSTEM, "", null, "",
                Component.translatable(bodyKey), gold, KIND, extra, notify);
    }

    /**
     * 機能: メッセージを開いたとき、報酬を一度だけ付与する。
     * 電子マネー（CobbleDollars）が使えないときは受け取り済みにせず、次に開いたときに再び試す。
     */
    public static void claim(ServerPlayer p, PhoneMessages.Msg m) {
        if (!KIND.equals(m.kind) || m.extra.getBoolean("claimed")) return;
        long reward = m.extra.getLong("reward");
        if (reward <= 0 || CobbleDollarsBridge.add(p, reward)) m.extra.putBoolean("claimed", true);
    }

    // ------------------------------------------------------------------ saving

    private static Achievements fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        Achievements a = new Achievements();
        ListTag players = nbt.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag c = players.getCompound(i);
            if (!c.hasUUID("u")) continue;
            Set<String> ids = new HashSet<>();
            ListTag list = c.getList("ids", Tag.TAG_STRING);
            for (int j = 0; j < list.size(); j++) ids.add(list.getString(j));
            a.done.put(c.getUUID("u"), ids);
        }
        return a;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag players = new ListTag();
        for (Map.Entry<UUID, Set<String>> en : done.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("u", en.getKey());
            ListTag ids = new ListTag();
            for (String id : en.getValue()) ids.add(net.minecraft.nbt.StringTag.valueOf(id));
            c.put("ids", ids);
            players.add(c);
        }
        nbt.put("players", players);
        return nbt;
    }
}
