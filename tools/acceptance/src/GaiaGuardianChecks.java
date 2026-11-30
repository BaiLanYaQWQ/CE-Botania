package acceptance;

import net.bailanya.cebotania.boss.GaiaArenaRules;
import net.bailanya.cebotania.boss.GaiaEncounterManager;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.relic.RelicDice;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class GaiaGuardianChecks {
    private static final int X = 2048;
    private static final int Z = 2048;
    private static final String ESSENCE = "botania:life_essence";
    private static final String TERRASTEEL = "botania:terrasteel_ingot";
    private static final String GAIA_INGOT = "botania:gaia_ingot";

    private GaiaGuardianChecks() {}

    static void run(JavaPlugin probe, World world) throws ReflectiveOperationException {
        var production = Bukkit.getPluginManager().getPlugin("CeBotania");
        var manager = Arrays.stream(EntityDeathEvent.getHandlerList().getRegisteredListeners())
                .filter(registration -> registration.getPlugin() == production)
                .map(registration -> registration.getListener())
                .filter(GaiaEncounterManager.class::isInstance)
                .map(GaiaEncounterManager.class::cast)
                .findFirst().orElseThrow(() -> new IllegalStateException("找不到生产盖亚死亡监听器"));
        NamespacedKey idKey = new NamespacedKey(production, "gaia_encounter");
        NamespacedKey modeKey = new NamespacedKey(production, "gaia_hard_mode");
        int y = world.getMaxHeight() - 16;
        Location center = new Location(world, X, y, Z);
        Block beacon = center.getBlock();
        Block obstruction = world.getBlockAt(X + 1, y + 2, Z);
        List<Block> fixture = new ArrayList<>();
        List<Block> pylons = new ArrayList<>();
        List<OnlinePlayer> players = new ArrayList<>();
        List<String> encounterIds = new ArrayList<>();
        List<EntityDeathEvent> deaths = new ArrayList<>();
        var monitor = new Listener() {};
        try {
            placeArena(world, beacon, fixture, pylons);
            GaiaArenaRules.Validation valid = GaiaArenaRules.validate(beacon);
            require(valid.valid(), "合法盖亚场地被拒绝：" + valid.reason());
            require(GaiaEncounterManager.healthForPlayers(1) == 320.0
                            && GaiaEncounterManager.healthForPlayers(2) == 480.0
                            && GaiaEncounterManager.healthForPlayers(4) == 640.0,
                    "盖亚多人生命缩放不符");
            require(GaiaEncounterManager.capDamage(90) == 32.0
                            && GaiaEncounterManager.capDamage(12) == 12.0, "盖亚单次伤害上限不符");

            for (int i = 0; i < 4; i++) players.add(OnlinePlayer.join(center.clone().add(2.5 + i, 0, 0.5)));
            Player killer = players.get(0).player();
            Player helper = players.get(1).player();
            Player bystander = players.get(2).player(); // 是场内生存玩家，但未造成有效伤害。
            OnlinePlayer offline = players.get(3);
            require(world.getNearbyPlayers(center, 15, 15, 15).containsAll(players.stream()
                    .map(OnlinePlayer::player).toList()), "盖亚仪式未能在场地发现全部测试玩家");

            Bukkit.getPluginManager().registerEvent(EntityDeathEvent.class, monitor, EventPriority.MONITOR,
                    (listener, event) -> {
                        var death = (EntityDeathEvent) event;
                        if (encounterIds.contains(death.getEntity().getPersistentDataContainer()
                                .get(idKey, PersistentDataType.STRING))) deaths.add(death);
                    }, probe);

            killer.getInventory().setItemInMainHand(BotaniaItems.create(ESSENCE));
            require(!clickBeacon(killer, beacon).isCancelled()
                            && itemCount(killer, ESSENCE) == 1 && arenaBosses(world, center, idKey, modeKey).isEmpty(),
                    "普通仪式错误地接受了盖亚之魂");
            killer.getInventory().setItemInMainHand(BotaniaItems.create(TERRASTEEL));
            setFixtureBlock(obstruction, Material.STONE, fixture);
            require(!GaiaArenaRules.validate(beacon).valid() && clickBeacon(killer, beacon).isCancelled()
                            && itemCount(killer, TERRASTEEL) == 1 && arenaBosses(world, center, idKey, modeKey).isEmpty(),
                    "受阻场地创建了守护者或消耗了材料");
            obstruction.setType(Material.AIR, false);

            LivingEntity normal = summon(killer, beacon, center, TERRASTEEL, false, idKey, modeKey, encounterIds);
            require(normal.getAttribute(Attribute.MAX_HEALTH).getValue() == 640.0 && normal.isInvulnerable(),
                    "普通盖亚的四人生命或初始无敌不符");
            require(normal.getEquipment().getItemInMainHand().isEmpty(), "普通盖亚仍持有生成武器");
            double introHealth = normal.getHealth();
            normal.damage(100, bystander);
            require(normal.getHealth() == introHealth, "召唤无敌期间覆盖了守护者生命");
            killer.getInventory().setItemInMainHand(BotaniaItems.create(TERRASTEEL));
            require(clickBeacon(killer, beacon).isCancelled() && itemCount(killer, TERRASTEEL) == 1
                            && arenaBosses(world, center, idKey, modeKey).equals(List.of(normal)),
                    "重复仪式创建了守护者或消耗了材料");
            killer.getInventory().setItemInMainHand(null);

            require(advanceInvulnerability(manager, normal, 180) == 160, "普通盖亚召唤无敌未持续 160 刻");
            verifyMineDamage(normal, bystander);
            hit(normal, helper);
            hit(normal, offline.player());
            offline.close();
            require(!offline.player().isOnline(), "已离场盖亚测试攻击者仍在线");
            kill(manager, normal, killer);
            verifyDeath(normal, killer, deaths, 1, idKey);
            verifyRewards(killer, helper, bystander, offline.player(), 8, 6);
            require(itemCount(killer, RelicDice.DICE) == 0 && itemCount(helper, RelicDice.DICE) == 0,
                    "普通盖亚发放了命运骰子");

            ItemStack hardSummon = craftGaiaIngot(killer);
            require(itemCount(killer, ESSENCE) == 4, "盖亚魂锭合成未恰好消耗四枚实战盖亚之魂");
            killer.getInventory().clear();
            helper.getInventory().clear();
            killer.getInventory().setItemInMainHand(hardSummon);
            LivingEntity hard = summon(killer, beacon, center, GAIA_INGOT, true, idKey, modeKey, encounterIds);
            require(hard.getAttribute(Attribute.ARMOR).getValue() == 15.0 && hard.isInvulnerable(),
                    "强化盖亚的护甲或初始无敌不符");
            require(advanceInvulnerability(manager, hard, 180) == 160, "强化盖亚召唤无敌未持续 160 刻");
            require(hard.getEquipment().getItemInMainHand().isEmpty(), "强化盖亚仍持有生成武器");
            bystander.setInvulnerable(false);
            try {
                double before = bystander.getHealth();
                // 保持目标在原地，给强化弹幕真实命中机会；不推进原版玩家/怪物移动。
                for (int tick = 0; tick < 140 && bystander.getHealth() == before; tick++) manager.run();
                require(bystander.getHealth() < before, "强化盖亚未对场内生存玩家造成主动伤害");
            } finally {
                bystander.setInvulnerable(true);
                bystander.setHealth(20);
                bystander.removePotionEffect(org.bukkit.potion.PotionEffectType.WITHER);
                bystander.removePotionEffect(org.bukkit.potion.PotionEffectType.BLINDNESS);
            }
            hit(hard, helper);
            kill(manager, hard, killer);
            verifyDeath(hard, killer, deaths, 2, idKey);
            verifyRewards(killer, helper, bystander, offline.player(), 16, 10);
            require(itemCount(killer, "botania:ancient_will_") == 1
                            && itemCount(helper, "botania:ancient_will_") == 1,
                    "强化盖亚没有为两名合格攻击者各发放一件远古意志");
            manager.run();
            verifyRewards(killer, helper, bystander, offline.player(), 16, 10);
            require(deaths.size() == 2 && arenaBosses(world, center, idKey, modeKey).isEmpty(),
                    "真实死亡后又结算了一次，或场地仍有守护者");
            verifyRelicDice(killer, helper, bystander, offline.player());
            probe.getLogger().info("CE_ACCEPT RELIC_DICE hard=bound_each normal=none bystander=none"
                    + " wrong_owner=blocked inventory_full=hand_replaced same_tick_second_hand=blocked");
            probe.getLogger().info("CE_ACCEPT GAIA_RITUAL arena=valid,obstructed pylons=4 normal=terrasteel hard=crafted_gaia_ingot");
            probe.getLogger().info("CE_ACCEPT GAIA_FIGHT intro_ticks=160 intro_damage=blocked health=320,480,640"
                    + " damage_cap=32 low_health_invulnerability=passed native_kills=2");
            probe.getLogger().info("CE_ACCEPT GAIA_REWARDS death_events=2 normal=killer:8,helper:6 hard=killer:16,helper:10"
                    + " hard_ancient_wills=one_each bystander=0 disconnected_helper=0 craft=kill_essence_to_gaia_ingot"
                    + " vanilla_drops=0 xp=0");
            probe.getLogger().info("CE_ACCEPT GAIA_CLEANUP duplicate_start=false deaths_once=true tagged_entities=0");
        } finally {
            HandlerList.unregisterAll(monitor);
            for (var entity : world.getEntities()) {
                if (encounterIds.contains(entity.getPersistentDataContainer().get(idKey, PersistentDataType.STRING))) {
                    entity.remove();
                }
            }
            for (Block block : pylons) CraftEngineBlocks.remove(block);
            for (Block block : fixture) block.setType(Material.AIR, false);
            for (OnlinePlayer player : players) player.close();
        }
    }

    private static void placeArena(World world, Block beacon, List<Block> fixture, List<Block> pylons) {
        int y = beacon.getY();
        for (int chunkX = (X - 12) >> 4; chunkX <= (X + 12) >> 4; chunkX++) {
            for (int chunkZ = (Z - 12) >> 4; chunkZ <= (Z + 12) >> 4; chunkZ++) world.getChunkAt(chunkX, chunkZ);
        }
        setFixtureBlock(beacon, Material.BEACON, fixture);
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                if (dx * dx + dz * dz > 144 || (Math.abs(dx) == 4 && Math.abs(dz) == 4)) continue;
                setFixtureBlock(world.getBlockAt(X + dx, y - 1, Z + dz), Material.IRON_BLOCK, fixture);
            }
        }
        for (int[] offset : new int[][]{{4, 4}, {4, -4}, {-4, 4}, {-4, -4}}) {
            Block block = world.getBlockAt(X + offset[0], y + 1, Z + offset[1]);
            require(block.getType().isAir() && CraftEngineBlocks.place(block.getLocation(), Key.of("botania:gaia_pylon"), false),
                    "无法放置盖亚水晶：" + block.getLocation());
            pylons.add(block);
        }
    }

    private static void setFixtureBlock(Block block, Material material, List<Block> fixture) {
        require(block.getType().isAir(), "盖亚验收方块位置已被占用：" + block.getLocation());
        block.setType(material, false);
        fixture.add(block);
    }

    private static PlayerInteractEvent clickBeacon(Player player, Block beacon) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
                player.getInventory().getItemInMainHand(), beacon, BlockFace.UP, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }

    private static LivingEntity summon(Player player, Block beacon, Location center, String material,
                                       boolean hard, NamespacedKey idKey, NamespacedKey modeKey, List<String> encounterIds) {
        require(BotaniaItems.isAny(player.getInventory().getItemInMainHand(), material), "缺少仪式材料：" + material);
        var event = clickBeacon(player, beacon);
        var bosses = arenaBosses(beacon.getWorld(), center, idKey, modeKey);
        bosses.forEach(boss -> encounterIds.add(boss.getPersistentDataContainer().get(idKey, PersistentDataType.STRING)));
        require(event.isCancelled() && player.getInventory().getItemInMainHand().isEmpty() && bosses.size() == 1,
                "召唤未生成唯一盖亚守护者或未扣除材料：" + material);
        LivingEntity boss = bosses.getFirst();
        require(boss.getPersistentDataContainer().getOrDefault(modeKey, PersistentDataType.BYTE, (byte) -1)
                == (hard ? 1 : 0), "盖亚模式标记不符：" + material);
        return boss;
    }

    private static List<LivingEntity> arenaBosses(World world, Location center, NamespacedKey idKey, NamespacedKey modeKey) {
        return world.getEntitiesByClass(LivingEntity.class).stream()
                .filter(e -> e.getPersistentDataContainer().has(idKey, PersistentDataType.STRING)
                        && e.getPersistentDataContainer().has(modeKey, PersistentDataType.BYTE))
                .filter(e -> e.getLocation().distanceSquared(center) <= 20 * 20).toList();
    }

    private static int advanceInvulnerability(GaiaEncounterManager manager, LivingEntity boss, int limit) {
        int ticks = 0;
        while (ticks < limit && boss.isValid() && boss.isInvulnerable()) {
            manager.run();
            ticks++;
        }
        require(boss.isValid() && !boss.isInvulnerable(), "盖亚在时限内未结束无敌，或提前消失：" + boss.getHealth());
        return ticks;
    }

    private static void verifyMineDamage(LivingEntity boss, Player player) throws ReflectiveOperationException {
        var type = Class.forName("net.bailanya.cebotania.boss.GaiaAttacks", true, GaiaEncounterManager.class.getClassLoader());
        var constructor = type.getDeclaredConstructor(LivingEntity.class);
        constructor.setAccessible(true);
        Object attacks = constructor.newInstance(boss);
        var tick = type.getDeclaredMethod("tick", List.class);
        var mines = type.getDeclaredField("mines");
        tick.setAccessible(true);
        mines.setAccessible(true);
        Location at = player.getLocation();
        // 把随机落点限制为玩家已有碰撞盒的位置，验证第 55 刻的真实伤害。
        var mineType = Class.forName(type.getName() + "$Mine", true, type.getClassLoader());
        var mineConstructor = mineType.getDeclaredConstructor(type, Location.class);
        mineConstructor.setAccessible(true);
        @SuppressWarnings("unchecked") var queue = (List<Object>) mines.get(attacks);
        queue.add(mineConstructor.newInstance(attacks, at));
        player.setInvulnerable(false);
        try {
            double before = player.getHealth();
            for (int i = 0; i < 54; i++) tick.invoke(attacks, List.of(player));
            require(player.getHealth() == before, "盖亚地雷在预警期提前伤害玩家");
            tick.invoke(attacks, List.of(player));
            require(player.getHealth() < before && queue.isEmpty()
                    && player.hasPotionEffect(org.bukkit.potion.PotionEffectType.WITHER), "盖亚地雷未造成伤害并施加凋零");
        } finally {
            player.setInvulnerable(true);
            player.setHealth(20);
            player.setNoDamageTicks(0);
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.WITHER);
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.BLINDNESS);
        }
    }

    private static void hit(LivingEntity boss, Player player) {
        double before = boss.getHealth();
        // 连续同步推进生产阶段，不等待世界实体自己的原版受击冷却。
        boss.setNoDamageTicks(0);
        boss.damage(100, player);
        double loss = before - boss.getHealth();
        require(loss > 0 && loss <= 32.001, "原版玩家伤害未减少盖亚生命或超过单次上限：" + loss);
    }

    private static void kill(GaiaEncounterManager manager, LivingEntity boss, Player killer) {
        int waveTicks = 0;
        for (int i = 0; i < 64 && !boss.isDead(); i++) {
            if (boss.isInvulnerable()) {
                double before = boss.getHealth();
                boss.setNoDamageTicks(0);
                boss.damage(100, killer);
                require(boss.getHealth() == before, "低血量无敌阶段接收了玩家伤害");
                waveTicks += advanceInvulnerability(manager, boss, 950);
            }
            hit(boss, killer);
            if (!boss.isDead()) manager.run();
        }
        require(boss.isDead(), "原版玩家伤害未击杀盖亚：" + boss.getHealth());
        require(waveTicks >= 900, "真实击杀未经过完整的低血量无敌召怪阶段：" + waveTicks);
    }

    private static void verifyDeath(LivingEntity boss, Player killer, List<EntityDeathEvent> deaths,
                                    int expected, NamespacedKey idKey) {
        require(deaths.size() == expected, "真实盖亚死亡事件次数：" + deaths.size() + "，预期：" + expected);
        var death = deaths.getLast();
        require(death.getEntity().equals(boss) && killer.equals(death.getEntity().getKiller())
                        && killer.equals(death.getDamageSource().getCausingEntity()) && !death.isCancelled(),
                "真实盖亚死亡事件的实体、击杀者或状态不符");
        require(death.getDrops().isEmpty() && death.getDroppedExp() == 0, "原版盖亚死亡掉落或经验未清零");
        String id = boss.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        require(boss.getWorld().getEntities().stream().noneMatch(e -> id.equals(e.getPersistentDataContainer()
                .get(idKey, PersistentDataType.STRING))), "盖亚死亡后仍有本场带标记的实体");
    }

    private static void verifyRewards(Player killer, Player helper, Player bystander, Player offline,
                                      int killerEssences, int helperEssences) {
        int killerActual = itemCount(killer, ESSENCE);
        int helperActual = itemCount(helper, ESSENCE);
        require(killerActual == killerEssences && helperActual == helperEssences,
                "真实盖亚奖励数量不符：击杀者=" + killerActual + "，助攻者=" + helperActual);
        require(Arrays.stream(bystander.getInventory().getContents()).allMatch(GaiaGuardianChecks::empty)
                        && Arrays.stream(offline.getInventory().getContents()).allMatch(GaiaGuardianChecks::empty),
                "未命中的场内旁观者或不在线的助攻者收到了奖励");
    }

    private static ItemStack craftGaiaIngot(Player killer) throws ReflectiveOperationException {
        var inventory = killer.getInventory();
        var source = Arrays.stream(inventory.getStorageContents()).filter(stack -> BotaniaItems.isAny(stack, ESSENCE))
                .findFirst().orElseThrow(() -> new IllegalStateException("找不到实战所得盖亚之魂"));
        ItemStack[] grid = new ItemStack[9];
        int[] positions = {1, 3, 5, 7};
        for (int position : positions) grid[position] = source.asOne();
        grid[4] = BotaniaItems.create(TERRASTEEL);
        var view = killer.openWorkbench(killer.getLocation(), true);
        require(view != null, "无法为盖亚魂锭打开工作台");
        try {
            var table = (CraftingInventory) view.getTopInventory();
            require(inventory.removeItem(source.asQuantity(positions.length)).isEmpty(), "无法转出实战盖亚之魂");
            table.setMatrix(grid);
            require(BotaniaItems.isAny(table.getResult(), GAIA_INGOT), "实战盖亚之魂无法匹配盖亚魂锭配方");
            // 与香盘下游配方回归相同，从原版结果槽取出物品，验证矩阵实际扣除。
            var handle = killer.getClass().getMethod("getHandle").invoke(killer);
            var menu = handle.getClass().getField("containerMenu").get(handle);
            var input = Class.forName("net.minecraft.world.inventory.ContainerInput");
            menu.getClass().getMethod("clicked", int.class, int.class, input,
                    Class.forName("net.minecraft.world.entity.player.Player")).invoke(menu, 0, 0,
                    input.getField("PICKUP").get(null), handle);
            ItemStack output = killer.getItemOnCursor().clone();
            require(BotaniaItems.isAny(output, GAIA_INGOT) && output.getAmount() == 1
                            && Arrays.stream(table.getMatrix()).allMatch(GaiaGuardianChecks::empty),
                    "工作台结果槽未给出盖亚魂锭或未消耗矩阵中的材料");
            return output;
        } finally {
            killer.setItemOnCursor(ItemStack.empty());
            killer.closeInventory();
        }
    }

    private static int itemCount(Player player, String id) {
        return Arrays.stream(player.getInventory().getContents()).filter(stack -> !empty(stack))
                .filter(stack -> id.endsWith("_") ? BotaniaItems.idOf(stack).startsWith(id) : BotaniaItems.isAny(stack, id))
                .mapToInt(ItemStack::getAmount).sum();
    }

    private static void verifyRelicDice(Player killer, Player helper, Player bystander, Player offline) {
        require(itemCount(killer, RelicDice.DICE) == 1 && itemCount(helper, RelicDice.DICE) == 1
                        && itemCount(bystander, RelicDice.DICE) == 0 && itemCount(offline, RelicDice.DICE) == 0,
                "强化盖亚的命运骰子奖励人数或数量不符");
        var inventory = killer.getInventory();
        var dice = Arrays.stream(inventory.getStorageContents())
                .filter(item -> BotaniaItems.isAny(item, RelicDice.DICE)).findFirst().orElseThrow();
        var helperDice = Arrays.stream(helper.getInventory().getStorageContents())
                .filter(item -> BotaniaItems.isAny(item, RelicDice.DICE)).findFirst().orElseThrow();
        require(RelicDice.isOwnedBy(dice, killer) && RelicDice.isOwnedBy(helperDice, helper),
                "强化盖亚的骰子未绑定到各自的领奖者");

        bystander.getInventory().setItemInMainHand(dice.clone());
        clickDice(bystander, EquipmentSlot.HAND);
        require(bystander.getInventory().getItemInMainHand().equals(dice), "其他玩家消耗了绑定骰子");

        var storage = inventory.getStorageContents();
        for (int slot = 0; slot < storage.length; slot++) {
            if (empty(storage[slot])) storage[slot] = ItemStack.of(Material.COBBLESTONE, 64);
        }
        inventory.setStorageContents(storage);
        inventory.setItemInMainHand(dice.clone());
        inventory.setItemInOffHand(dice.clone());
        require(inventory.firstEmpty() == -1, "满背包用例留有空槽");
        clickDice(killer, EquipmentSlot.HAND);
        var ring = inventory.getItemInMainHand();
        require(BotaniaItems.isAny(ring, "botania:thor_ring", "botania:odin_ring", "botania:loki_ring")
                        && RelicDice.isOwnedBy(ring, killer),
                "骰子未在原手位替换为同一所有者的戒指");
        clickDice(killer, EquipmentSlot.OFF_HAND);
        require(inventory.getItemInOffHand().equals(dice), "同一次交互消耗了两枚骰子");
    }

    private static void clickDice(Player player, EquipmentSlot hand) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR,
                player.getInventory().getItem(hand), null, BlockFace.SELF, hand);
        event.callEvent();
    }

    private static boolean empty(ItemStack stack) {
        return stack == null || stack.isEmpty();
    }

    private record OnlinePlayer(Player player, Object handle, Object channel, List<Object> online,
                                Map<UUID, Object> byId) implements AutoCloseable {
        @SuppressWarnings("unchecked")
        static OnlinePlayer join(Location location) throws ReflectiveOperationException {
            Player player = TabletChecks.createPlayer(location.getWorld());
            var handle = player.getClass().getMethod("getHandle").invoke(player);
            handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                    .invoke(handle, location.getX(), location.getY(), location.getZ());
            BeltPendantChecks.clientLoaded(handle);
            var craft = Bukkit.getServer();
            var server = craft.getClass().getMethod("getServer").invoke(craft);
            var playerList = server.getClass().getMethod("getPlayerList").invoke(server);
            var online = (List<Object>) playerList.getClass().getMethod("getPlayers").invoke(playerList);
            var byId = (Map<UUID, Object>) playerList.getClass().getMethod("getPlayersByUUID").invoke(playerList);
            // 世界名册用于附近玩家，服务端名册用于 Bukkit.getPlayer 与在线资格；不执行真实登录握手。
            var channel = SnowflakeChecks.connect(player);
            var joined = new OnlinePlayer(player, handle, channel, online, byId);
            online.add(handle);
            byId.put(player.getUniqueId(), handle);
            try {
                player.setGameMode(GameMode.SURVIVAL);
                player.setInvulnerable(true);
                require(Bukkit.getPlayer(player.getUniqueId()) == player && player.isOnline(), "盖亚测试玩家未上线");
                return joined;
            } catch (RuntimeException failure) {
                joined.close();
                throw failure;
            }
        }

        @Override
        public void close() throws ReflectiveOperationException {
            if (!byId.remove(player.getUniqueId(), handle)) return;
            online.remove(handle);
            try {
                SnowflakeChecks.disconnect(player);
            } finally {
                channel.getClass().getMethod("finishAndReleaseAll").invoke(channel);
            }
        }
    }

    private static void require(boolean condition, String failure) {
        if (!condition) throw new IllegalStateException(failure);
    }
}
