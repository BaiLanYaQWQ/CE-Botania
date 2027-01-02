package net.bailanya.cebotania;

import net.bailanya.cebotania.block.ApothecaryBehavior;
import net.bailanya.cebotania.block.SlabItemBehavior;
import net.bailanya.cebotania.block.FlowerBehavior;
import net.bailanya.cebotania.block.GroundPlantBehavior;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMenu;
import net.bailanya.cebotania.bauble.MagnetRings;
import net.bailanya.cebotania.bauble.FlugelTiara;
import net.bailanya.cebotania.bauble.Spectator;
import net.bailanya.cebotania.bauble.ThirdEye;
import net.bailanya.cebotania.bauble.TinyPlanet;
import net.bailanya.cebotania.block.PureDaisyBehavior;
import net.bailanya.cebotania.block.RunicAltarBehavior;
import net.bailanya.cebotania.block.TerrasteelBehavior;
import net.bailanya.cebotania.block.AlfheimPortalBehavior;
import net.bailanya.cebotania.block.AlfheimTrade;
import net.bailanya.cebotania.block.ManaPoolBehavior;
import net.bailanya.cebotania.block.SpreaderBehavior;
import net.bailanya.cebotania.command.BotaniaCommand;
import net.bailanya.cebotania.recipe.RecipeBook;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 植物魔法（Botania）在 Paper + CraftEngine 上的复刻。
 *
 * <p>分工：资源包（{@code pack/}）负责物品、方块、模型与语言；CraftEngine 负责
 * 注册它们并把配方写进原版工作台；本插件只承担玩法逻辑 —— 魔力账本、
 * 花的行为、灌注与仪式。</p>
 */
public final class CeBotaniaPlugin extends JavaPlugin {

    private net.bailanya.cebotania.bauble.SnowflakePendant snowflake;
    private FlugelTiara tiara;
    private net.bailanya.cebotania.bauble.BeltAndPendantEffects accessories;
    private net.bailanya.cebotania.brew.VialMergeRecipe vialMerge;
    private RecipeBook recipes;
    private net.bailanya.cebotania.lexicon.Lexicon lexicon;
    private net.bailanya.cebotania.listener.ManaRepair manaRepair;
    private net.bailanya.cebotania.core.TickBus tickBus;
    private net.bailanya.cebotania.boss.GaiaEncounterManager gaiaEncounters;
    private net.bailanya.cebotania.relic.HeldRelics heldRelics;

    public RecipeBook recipes() {
        return this.recipes;
    }

    private net.bailanya.cebotania.armor.ArmorEffects armorEffects;
    private final net.bailanya.cebotania.flower.FloatingFlowers floating = new net.bailanya.cebotania.flower.FloatingFlowers(this);
    private final net.bailanya.cebotania.flower.BubbleFields bubbles = new net.bailanya.cebotania.flower.BubbleFields();
    private final net.bailanya.cebotania.block.PylonAnimation pylons = new net.bailanya.cebotania.block.PylonAnimation(this);

    @Override
    public void onLoad() {
        EmbeddedPack.install(this);
    }

    @Override
    public void onEnable() {
        // 0) 语言表：物品名在服务端也要能查（客户端翻译拿不到）
        net.bailanya.cebotania.i18n.I18n.install(this);

        // 1) 配方与标签：一次读完，之后再怎么重载 CE 都还在内存里
        this.recipes = RecipeBook.load(getClassLoader());
        net.bailanya.cebotania.core.BotaniaRuntime.installRecipes(this.recipes);
        getLogger().info(this.recipes.summary());

        // 2) 方块行为必须在 CE 载包之前注册（config.yml 的 delay-configuration-load 默认开启）
        net.bailanya.cebotania.block.DeviceBehavior.register();
        net.bailanya.cebotania.block.TinyPlanetBehavior.register();
        net.bailanya.cebotania.block.SparkChangerBehavior.register();
        net.bailanya.cebotania.block.CellController.register();
        BlockBehaviors.register(GroundPlantBehavior.KEY, GroundPlantBehavior.factory());
        BlockBehaviors.register(FlowerBehavior.KEY, FlowerBehavior.flowerFactory());
        BlockBehaviors.register(PureDaisyBehavior.KEY, PureDaisyBehavior.pureDaisyFactory());
        BlockBehaviors.register(net.bailanya.cebotania.block.BreweryBehavior.KEY, net.bailanya.cebotania.block.BreweryBehavior.factory());
        BlockBehaviors.register(net.bailanya.cebotania.block.IncensePlateBehavior.KEY, net.bailanya.cebotania.block.IncensePlateBehavior.factory());
        BlockBehaviors.register(RunicAltarBehavior.KEY, RunicAltarBehavior.runicFactory());
        BlockBehaviors.register(TerrasteelBehavior.KEY, TerrasteelBehavior.factory(this));
        var alfheimTrade = new AlfheimTrade(this.recipes);
        BlockBehaviors.register(AlfheimPortalBehavior.KEY, AlfheimPortalBehavior.factory(alfheimTrade));
        net.bailanya.cebotania.recipe.ManaRingCrafting.register();
        net.bailanya.cebotania.armor.ArmorCrafting.register();
        BlockBehaviors.register(net.bailanya.cebotania.block.BellowsBehavior.KEY, net.bailanya.cebotania.block.BellowsBehavior.factory());
        BlockBehaviors.register(ManaPoolBehavior.KEY, ManaPoolBehavior.factory(this));
        BlockBehaviors.register(net.bailanya.cebotania.block.ManaPumpBehavior.KEY,
                net.bailanya.cebotania.block.ManaPumpBehavior.factory());
        net.bailanya.cebotania.block.ManaEnchanterBehavior.register(this);
        SpreaderBehavior.register();
        ApothecaryBehavior.register();
        ItemBehaviors.register(net.bailanya.cebotania.listener.TorchPickaxe.KEY, (pack, path, id, section) -> new net.bailanya.cebotania.listener.TorchPickaxe());
        ItemBehaviors.register(SlabItemBehavior.KEY, SlabItemBehavior.factory());

        // 2b) 植物魔法辞典：索引界面 + 成书阅读
        this.lexicon = net.bailanya.cebotania.lexicon.Lexicon.load(getClassLoader());
        getLogger().info(this.lexicon.summary());

        // 3) 逐刻调度：方块实体自己登记，这里只负责按刻推
        this.tickBus = new net.bailanya.cebotania.core.TickBus(this);
        net.bailanya.cebotania.core.BotaniaRuntime.install(this.tickBus);
        this.tickBus.start();

        // 4) 自检（默认开；不想看日志就关掉 debug.self-test）
        saveDefaultConfig();
        if (getConfig().getBoolean("debug.self-test", false)) {
            Bukkit.getScheduler().runTaskLater(this,
                    () -> new net.bailanya.cebotania.debug.SelfTest(this).run(), 100L);
        }

        // 4.6) 火花网络：每 10 tick 搬运一次魔力
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (var world : Bukkit.getWorlds()) {
                try {
                    net.bailanya.cebotania.block.SparkNetwork.tick(world);
                } catch (Throwable ignored) {
                    // 单个世界出错不影响其它世界
                }
            }
        }, 40L, 10L);

        // 5) 事件：打花掉花瓣
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.PetalDropListener(), this);
        this.gaiaEncounters = new net.bailanya.cebotania.boss.GaiaEncounterManager(this);
        Bukkit.getPluginManager().registerEvents(this.gaiaEncounters, this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.boss.GaiaRitualListener(this.gaiaEncounters), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.GroundPlantSupport(this), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.TickAutoRegister(this), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.SoilTurning(), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.SparkListener(), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.listener.PylonEnchant(), this);
        Bukkit.getPluginManager().registerEvents(
                new net.bailanya.cebotania.lexicon.LexiconListener(this.lexicon), this);
        var equipment = new BaubleEquipment();
        var shatterer = new net.bailanya.cebotania.listener.TerraShatterer(equipment);
        var odin = new net.bailanya.cebotania.relic.OdinRing(equipment);
        var crystalBow = new net.bailanya.cebotania.listener.CrystalBow(equipment);
        this.manaRepair = new net.bailanya.cebotania.listener.ManaRepair(this, equipment);
        Bukkit.getPluginManager().registerEvents(this.manaRepair, this);

        var baubleMenu = new BaubleMenu(this, equipment);
        var correction = new net.bailanya.cebotania.bauble.CorrectionRing(equipment, manaRepair);
        Bukkit.getScheduler().runTaskTimer(this, correction, 1L, 1L);
        var magnets = new MagnetRings(equipment);
        var aura = new net.bailanya.cebotania.bauble.AuraRings(equipment);
        Bukkit.getScheduler().runTaskTimer(this, aura, 1L, 1L);
        var events = Bukkit.getPluginManager();
        events.registerEvents(new net.bailanya.cebotania.relic.RelicDice(), this);
        heldRelics = new net.bailanya.cebotania.relic.HeldRelics(equipment);
        events.registerEvents(heldRelics, this);
        events.registerEvents(new net.bailanya.cebotania.listener.EnderAirBottling(), this);
        events.registerEvents(odin, this);
        events.registerEvents(equipment.loki(), this);
        events.registerEvents(shatterer, this);
        events.registerEvents(new net.bailanya.cebotania.listener.TerraTools(this, shatterer, equipment.loki()), this);
        Bukkit.getOnlinePlayers().forEach(player -> net.bailanya.cebotania.relic.OdinRing.refresh(player, equipment));
        this.armorEffects = new net.bailanya.cebotania.armor.ArmorEffects(this, equipment, aura);
        events.registerEvents(armorEffects, this);
        events.registerEvents(crystalBow, this);
        events.registerEvents(new net.bailanya.cebotania.flower.FloralFertilizer(), this);
        events.registerEvents(new net.bailanya.cebotania.listener.MysticalFlowerReload(this), this);
        events.registerEvents(new net.bailanya.cebotania.flower.PastureSeeds(this), this);
        events.registerEvents(new net.bailanya.cebotania.flower.FlowerPouch(), this);
        events.registerEvents(new net.bailanya.cebotania.flower.MobFlowers(), this);
        net.bailanya.cebotania.flower.Entropinnyum.setPenalizeDuplicated(
                getConfig().getBoolean("flowers.entropinnyum.penalize_duplicated_tnt", true));
        events.registerEvents(new net.bailanya.cebotania.flower.Entropinnyum(), this);
        events.registerEvents(new net.bailanya.cebotania.flower.SpectrolusItems(), this);
        events.registerEvents(new net.bailanya.cebotania.flower.RafflowsiaItems(), this);
        events.registerEvents(new net.bailanya.cebotania.brew.BrewEffects(), this);
        vialMerge = new net.bailanya.cebotania.brew.VialMergeRecipe();
        vialMerge.register();
        events.registerEvents(vialMerge, this);
        events.registerEvents(new net.bailanya.cebotania.listener.VitreousPickaxe(this), this);
        events.registerEvents(new net.bailanya.cebotania.listener.ElementiumTools(), this);
        events.registerEvents(new net.bailanya.cebotania.listener.ElementiumAxeEnchanting(), this);
        events.registerEvents(new net.bailanya.cebotania.listener.ElementiumMining(this, recipes.tags()), this);
        events.registerEvents(new net.bailanya.cebotania.armor.SkiesRod(equipment), this);
        events.registerEvents(new net.bailanya.cebotania.armor.AncientWills(), this);
        Bukkit.getScheduler().runTaskTimer(this, armorEffects, 1L, 1L);
        events.registerEvents(floating, this);
        events.registerEvents(bubbles, this);
        Bukkit.getScheduler().runTaskTimer(this, floating, 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, bubbles, 1L, 10L);
        for (var world : Bukkit.getWorlds()) for (var chunk : world.getLoadedChunks()) bubbles.recover(chunk);
        events.registerEvents(pylons, this);
        Bukkit.getScheduler().runTaskTimer(this, pylons, 1L, 4L);
        events.registerEvents(new SpreaderBehavior.Interactions(), this);
        events.registerEvents(new ApothecaryBehavior.Interactions(), this);
        events.registerEvents(new net.bailanya.cebotania.block.ManaPoolInteractions(), this);
        events.registerEvents(new net.bailanya.cebotania.entity.ManaPoolMinecart(this), this);
        events.registerEvents(new net.bailanya.cebotania.block.ImbuedMobs(), this);
        events.registerEvents(new net.bailanya.cebotania.listener.ManaTabletListener(), this);
        events.registerEvents(new net.bailanya.cebotania.listener.DecorationUpgrade(this), this);
        events.registerEvents(new net.bailanya.cebotania.block.MachineShapes(), this);
        events.registerEvents(new net.bailanya.cebotania.block.MachineController.Interactions(), this);
        var reach = new net.bailanya.cebotania.bauble.ReachRing(equipment);
        events.registerEvents(reach, this);
        Bukkit.getOnlinePlayers().forEach(reach::refresh);
        var miningWater = new net.bailanya.cebotania.bauble.MiningWaterRings(equipment);
        events.registerEvents(miningWater, this);
        Bukkit.getScheduler().runTaskTimer(this, miningWater, 1L, 1L);
        var dodge = new net.bailanya.cebotania.bauble.DodgeRing(equipment);
        events.registerEvents(dodge, this);
        Bukkit.getScheduler().runTaskTimer(this, dodge, 1L, 1L);
        accessories = new net.bailanya.cebotania.bauble.BeltAndPendantEffects(equipment);
        events.registerEvents(accessories, this);
        Bukkit.getOnlinePlayers().forEach(accessories::refresh);
        Bukkit.getScheduler().runTaskTimer(this, accessories, 1L, 1L);
        snowflake = equipment.snowflake();
        events.registerEvents(snowflake, this);
        events.registerEvents(equipment.cloudAmulets(), this);
        events.registerEvents(equipment, this);
        tiara = new FlugelTiara(equipment);
        events.registerEvents(tiara, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            boolean scan = Bukkit.getCurrentTick() % 4 == 0;
            var planets = new java.util.ArrayList<org.bukkit.Location>();
            for (var player : Bukkit.getOnlinePlayers()) {
                tiara.tick(player);
                odin.tick(player);
                shatterer.tick(player);
                net.bailanya.cebotania.relic.RelicBinding.tick(player);
                heldRelics.tick(player);
                if (player.isDead() || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
                if (TinyPlanet.wornBy(player, equipment)) planets.add(player.getEyeLocation());
                ThirdEye.tick(player, equipment);
                if (scan) {
                    Spectator.tick(player, equipment);
                    net.bailanya.cebotania.block.DeviceBehavior.showWandStatus(player);
                }
            }
            heldRelics.tickWeapons();
            net.bailanya.cebotania.bauble.TinyPlanet.appendBlockCenters(planets);
            tickBus.bursts().tick(planets);
        }, 1L, 1L);
        events.registerEvents(baubleMenu, this);
        events.registerEvents(new net.bailanya.cebotania.bauble.TemperanceStone(), this);
        events.registerEvents(magnets, this);
        Bukkit.getScheduler().runTaskTimer(this, magnets, 1L, 1L);
        java.util.Objects.requireNonNull(getCommand("baubles")).setExecutor(baubleMenu);

        // 6) 命令
        java.util.Objects.requireNonNull(getCommand("lexicon")).setExecutor((sender, cmd, label, args) -> {
            if (sender instanceof org.bukkit.entity.Player player
                    && net.bailanya.cebotania.lexicon.LexiconListener.holdingBook(player)) {
                this.lexicon.navigate(player, args);
            }
            return true;
        });

        PluginCommand command = getCommand("botania");
        if (command != null) {
            BotaniaCommand executor = new BotaniaCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        getLogger().info("植物魔法已启用（CraftEngine 侧注册 " + CraftEngineItems.loadedItems().size() + " 个物品）");
    }

    @Override
    public void onDisable() {
        if (heldRelics != null) heldRelics.close();
        if (gaiaEncounters != null) gaiaEncounters.close();
        floating.close();
        bubbles.close();
        pylons.close();
        if (vialMerge != null) vialMerge.close();
        if (armorEffects != null) armorEffects.clearPixies();
        if (accessories != null) accessories.close();
        if (snowflake != null) Bukkit.getOnlinePlayers().forEach(snowflake::clear);
        if (tiara != null) Bukkit.getOnlinePlayers().forEach(tiara::clear);
        Bukkit.getOnlinePlayers().forEach(net.bailanya.cebotania.bauble.BeltAndPendantEffects::clear);
        Bukkit.getOnlinePlayers().forEach(net.bailanya.cebotania.bauble.ReachRing::clear);
        Bukkit.getOnlinePlayers().forEach(net.bailanya.cebotania.relic.OdinRing::clear);
        Bukkit.getOnlinePlayers().forEach(net.bailanya.cebotania.bauble.MiningWaterRings::clear);
        if (this.tickBus != null) {
            this.tickBus.stop();
        }
        net.bailanya.cebotania.bauble.TinyPlanet.clearBlockCenters();
        net.bailanya.cebotania.core.BotaniaRuntime.uninstall();
        getLogger().info("植物魔法已停用");
    }

    public net.bailanya.cebotania.lexicon.Lexicon lexicon() {
        return this.lexicon;
    }

    public net.bailanya.cebotania.listener.ManaRepair manaRepair() {
        return this.manaRepair;
    }

    public net.bailanya.cebotania.core.TickBus tickBus() {
        return this.tickBus;
    }
}
