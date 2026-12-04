package dev.tcgshop.world;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * Card and pack drops (1.0), drawn with {@link TrashLoot} from the sets that are unlocked right now.
 * <ul>
 *   <li>hostile mobs killed by a player: card 0.2 %, pack 0.1 %;</li>
 *   <li>every minecraft:chests/* loot table (structure root chests): pack 0.2 %, card 0.1 %.</li>
 * </ul>
 */
public final class WorldDropHooks {
    static final float MOB_CARD_CHANCE = 0.002f;
    static final float MOB_PACK_CHANCE = 0.001f;
    static final float CHEST_PACK_CHANCE = 0.002f;
    static final float CHEST_CARD_CHANCE = 0.001f;

    private static final WorldDropHooks INSTANCE = new WorldDropHooks();

    private WorldDropHooks() {}

    /** Called from WorldLoot.register(). */
    static void register() {
        NeoForge.EVENT_BUS.register(INSTANCE);
    }

    // ------------------------------------------------------------------ mobs

    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Enemy)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer)) return;
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;

        RandomSource r = level.getRandom();
        // ItemEntity is built by hand and added to the drop list: spawnAtLocation would spawn it AND list it
        if (r.nextFloat() < MOB_PACK_CHANCE) {
            ItemStack pack = TrashLoot.randomPack(r);
            if (!pack.isEmpty()) event.getDrops().add(drop(level, event, pack));
        }
        if (r.nextFloat() < MOB_CARD_CHANCE) {
            ItemStack card = TrashLoot.randomUnlockedCard(r);
            if (!card.isEmpty()) event.getDrops().add(drop(level, event, card));
        }
    }

    private static ItemEntity drop(ServerLevel level, LivingDropsEvent event, ItemStack stack) {
        var e = event.getEntity();
        return new ItemEntity(level, e.getX(), e.getY() + 0.5, e.getZ(), stack);
    }

    // ------------------------------------------------------------------ chests

    private static final ResourceLocation PACK_FN_ID = id("draw_pack");
    private static final ResourceLocation CARD_FN_ID = id("draw_card");

    static final LootItemFunctionType<DrawFunction> PACK_FN_TYPE = Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE,
            PACK_FN_ID, new LootItemFunctionType<>(DrawFunction.PACK_CODEC));
    static final LootItemFunctionType<DrawFunction> CARD_FN_TYPE = Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE,
            CARD_FN_ID, new LootItemFunctionType<>(DrawFunction.CARD_CODEC));

    @SubscribeEvent
    public void onLootTableLoad(LootTableLoadEvent event) {
        ResourceLocation name = event.getName();
        if (!"minecraft".equals(name.getNamespace()) || !name.getPath().startsWith("chests/")) return;

        // one roll per pool; the chance condition gates the draw, the function replaces PAPER with the drawn stack
        event.getTable().addPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(CHEST_PACK_CHANCE))
                .add(LootItem.lootTableItem(Items.PAPER).apply(new DrawFunction(true)))
                .build());
        event.getTable().addPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(CHEST_CARD_CHANCE))
                .add(LootItem.lootTableItem(Items.PAPER).apply(new DrawFunction(false)))
                .build());
    }

    /** Replaces the stack with a pack or card drawn from the unlocked sets. Serialised with its own type. */
    public record DrawFunction(boolean pack) implements LootItemFunction {
        static final MapCodec<DrawFunction> PACK_CODEC = MapCodec.unit(() -> new DrawFunction(true));
        static final MapCodec<DrawFunction> CARD_CODEC = MapCodec.unit(() -> new DrawFunction(false));

        @Override
        public ItemStack apply(ItemStack stack, LootContext context) {
            RandomSource r = context.getRandom();
            return pack ? TrashLoot.randomPack(r) : TrashLoot.randomUnlockedCard(r);
        }

        @Override
        public LootItemFunctionType<? extends LootItemFunction> getType() {
            return pack ? PACK_FN_TYPE : CARD_FN_TYPE;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }
}
