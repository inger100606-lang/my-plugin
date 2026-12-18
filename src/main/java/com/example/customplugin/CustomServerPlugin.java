package com.example.customplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerDeathEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CustomServerPlugin extends JavaPlugin implements Listener {

    private static final int CHUNK_COST_DIAMONDS = 32;
    private static final int MAX_PROTECTION_LEVEL = 7;
    private static final int MAX_SHARPNESS_LEVEL = 10;
    private static final int DRAGON_DROP_LEVELS = 60;

    private final Map<String, UUID> chunkOwners = new HashMap<>();
    private File chunksFile;
    private FileConfiguration chunksConfig;
    private NamespacedKey smeltingEggKey;
    private NamespacedKey netheriteUpgradeRecipeKey;

    @Override
    public void onEnable() {
        this.smeltingEggKey = new NamespacedKey(this, "smelting_egg");
        this.netheriteUpgradeRecipeKey = new NamespacedKey(this, "netherite_upgrade_template_recipe");
        loadChunksData();
        registerNetheriteUpgradeTemplateRecipe();
        getServer().getPluginManager().registerEvents(this, this);
        startDragonEggBuffTask();
        getLogger().info("CustomServerPlugin (Paper 1.21.4) 활성화 완료!");
    }

    @Override
    public void onDisable() {
        saveChunksData();
    }

    // 네더라이트 강화 형판 조합법 등록
    // [다이아몬드, 빈공간, 다이아몬드]
    // [금,         다이아몬드, 금]
    // [다이아몬드, 빈공간, 다이아몬드]
    private void registerNetheriteUpgradeTemplateRecipe() {
        if (getServer().getRecipe(netheriteUpgradeRecipeKey) != null) {
            getServer().removeRecipe(netheriteUpgradeRecipeKey);
        }
        ItemStack template = new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1);
        ShapedRecipe recipe = new ShapedRecipe(netheriteUpgradeRecipeKey, template);
        recipe.shape(
                "D D",
                "GDG",
                "D D"
        );
        recipe.setIngredient('D', Material.DIAMOND);
        recipe.setIngredient('G', Material.GOLD_INGOT);
        getServer().addRecipe(recipe);
    }

    // 드래곤 알 보유 시 신속 1, 성급함 1 (접속 중인 모든 플레이어 대상)
    private void startDragonEggBuffTask() {
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                if (hasDragonEgg(player)) {
                    player.addPotionEffect(new PotionEffect(
                            PotionEffectType.SPEED, 60, 0, true, false, true
                    ));
                    player.addPotionEffect(new PotionEffect(
                            PotionEffectType.HASTE, 60, 0, true, false, true
                    ));
                }
            }
        }, 20L, 20L);
    }

    private boolean hasDragonEgg(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.DRAGON_EGG && item.getAmount() > 0) {
                return true;
            }
        }
        ItemStack offHand = player.getInventory().getItemInOffHand();
        return offHand.getType() == Material.DRAGON_EGG && offHand.getAmount() > 0;
    }

    private String chunkKey(Chunk chunk) {
        return chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
    }

    private void loadChunksData() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        chunksFile = new File(getDataFolder(), "chunks.yml");
        if (!chunksFile.exists()) {
            try {
                chunksFile.createNewFile();
            } catch (IOException e) {
                getLogger().severe("chunks.yml 생성 실패: " + e.getMessage());
            }
        }
        chunksConfig = YamlConfiguration.loadConfiguration(chunksFile);
        for (String key : chunksConfig.getKeys(false)) {
            String uuidStr = chunksConfig.getString(key);
            if (uuidStr != null) {
                try {
                    chunkOwners.put(key, UUID.fromString(uuidStr));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void saveChunksData() {
        chunksConfig = new YamlConfiguration();
        for (Map.Entry<String, UUID> entry : chunkOwners.entrySet()) {
            chunksConfig.set(entry.getKey(), entry.getValue().toString());
        }
        try {
            chunksConfig.save(chunksFile);
        } catch (IOException e) {
            getLogger().severe("chunks.yml 저장 실패: " + e.getMessage());
        }
    }

    private UUID getOwner(Chunk chunk) {
        return chunkOwners.get(chunkKey(chunk));
    }

    private boolean isBlockedForPlayer(Player player, Chunk chunk) {
        if (player.hasPermission("customplugin.admin")) {
            return false;
        }
        UUID owner = getOwner(chunk);
        return owner != null && !owner.equals(player.getUniqueId());
    }

    // 1. /청크구매 명령어
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("청크구매")) {
            return false;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("플레이어만 사용할 수 있는 명령어입니다.");
            return true;
        }

        Chunk chunk = player.getLocation().getChunk();
        String key = chunkKey(chunk);
        UUID currentOwner = chunkOwners.get(key);

        if (currentOwner != null) {
            if (currentOwner.equals(player.getUniqueId())) {
                player.sendMessage(Component.text("이미 당신이 소유한 청크입니다!", NamedTextColor.YELLOW));
            } else {
                player.sendMessage(Component.text("이미 다른 플레이어가 구매한 청크입니다!", NamedTextColor.RED));
            }
            return true;
        }

        if (!hasEnoughDiamonds(player, CHUNK_COST_DIAMONDS)) {
            player.sendMessage(Component.text("청크를 구매하려면 다이아몬드 " + CHUNK_COST_DIAMONDS + "개가 필요합니다!", NamedTextColor.RED));
            return true;
        }

        removeDiamonds(player, CHUNK_COST_DIAMONDS);
        chunkOwners.put(key, player.getUniqueId());
        saveChunksData();

        player.sendMessage(Component.text("다이아몬드 " + CHUNK_COST_DIAMONDS + "개를 사용해 청크를 구매했습니다! (" + chunk.getX() + ", " + chunk.getZ() + ")", NamedTextColor.GREEN));
        return true;
    }

    private boolean hasEnoughDiamonds(Player player, int amount) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.DIAMOND) {
                count += item.getAmount();
            }
        }
        return count >= amount;
    }

    private void removeDiamonds(Player player, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item != null && item.getType() == Material.DIAMOND) {
                int take = Math.min(remaining, item.getAmount());
                item.setAmount(item.getAmount() - take);
                if (item.getAmount() <= 0) {
                    contents[i] = null;
                }
                remaining -= take;
            }
        }
        player.getInventory().setContents(contents);
    }

    // 2. 구매된 청크 내 이동 외 모든 상호작용 차단
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreakInOwnedChunk(BlockBreakEvent event) {
        if (isBlockedForPlayer(event.getPlayer(), event.getBlock().getChunk())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlaceInOwnedChunk(BlockPlaceEvent event) {
        if (isBlockedForPlayer(event.getPlayer(), event.getBlock().getChunk())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractInOwnedChunk(PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        Chunk targetChunk = (clicked != null) ? clicked.getChunk() : event.getPlayer().getLocation().getChunk();
        if (isBlockedForPlayer(event.getPlayer(), targetChunk)) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntityInOwnedChunk(PlayerInteractEntityEvent event) {
        if (isBlockedForPlayer(event.getPlayer(), event.getRightClicked().getChunk())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDropItemInOwnedChunk(PlayerDropItemEvent event) {
        if (isBlockedForPlayer(event.getPlayer(), event.getPlayer().getLocation().getChunk())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickupItemInOwnedChunk(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            if (isBlockedForPlayer(player, event.getItem().getChunk())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamageInOwnedChunk(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        Player attacker = null;
        if (damager instanceof Player p) {
            attacker = p;
        } else if (damager instanceof Arrow arrow && arrow.getShooter() instanceof Player p) {
            attacker = p;
        }

        if (attacker != null && isBlockedForPlayer(attacker, event.getEntity().getChunk())) {
            event.setCancelled(true);
            attacker.sendActionBar(Component.text("다른 플레이어의 보호된 청크입니다.", NamedTextColor.RED));
            return;
        }

        if (event.getEntity() instanceof Player victim && isBlockedForPlayer(victim, victim.getLocation().getChunk())) {
            event.setCancelled(true);
        }
    }

    // 3. 모루에서 보호(최대 7), 날카로움(최대 10) 끼리끼리 합성
    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        AnvilInventory inv = event.getInventory();
        ItemStack first = inv.getFirstItem();
        ItemStack second = inv.getSecondItem();

        if (first == null || second == null || first.getType() == Material.AIR || second.getType() == Material.AIR) {
            return;
        }
        if (first.getType() != second.getType()) {
            return;
        }

        ItemStack result = first.clone();
        ItemMeta meta = result.getItemMeta();
        if (meta == null) {
            return;
        }

        boolean changed = false;
        int extraRepairCost = 0;

        int prot1 = first.getEnchantmentLevel(Enchantment.PROTECTION);
        int prot2 = second.getEnchantmentLevel(Enchantment.PROTECTION);
        if (prot1 > 0 && prot1 == prot2 && prot1 < MAX_PROTECTION_LEVEL) {
            int nextProt = prot1 + 1;
            meta.addEnchant(Enchantment.PROTECTION, nextProt, true);
            changed = true;
            extraRepairCost += nextProt * 2;
        }

        int sharp1 = first.getEnchantmentLevel(Enchantment.SHARPNESS);
        int sharp2 = second.getEnchantmentLevel(Enchantment.SHARPNESS);
        if (sharp1 > 0 && sharp1 == sharp2 && sharp1 < MAX_SHARPNESS_LEVEL) {
            int nextSharp = sharp1 + 1;
            meta.addEnchant(Enchantment.SHARPNESS, nextSharp, true);
            changed = true;
            extraRepairCost += nextSharp * 2;
        }

        if (changed) {
            result.setItemMeta(meta);
            event.setResult(result);
            int currentCost = inv.getRepairCost();
            inv.setRepairCost(Math.max(1, currentCost + extraRepairCost));
        }
    }

    // 4. 엔더 드래곤 처치 시(첫 처치 및 부활 후 재처치 포함) 60레벨 경험치 드롭
    @EventHandler
    public void onDragonDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof EnderDragon dragon)) {
            return;
        }
        int totalExpFor60Levels = expNeededForLevel(DRAGON_DROP_LEVELS);
        event.setDroppedExp(0);

        Location loc = dragon.getLocation();
        World world = dragon.getWorld();
        int remaining = totalExpFor60Levels;

        while (remaining > 0) {
            int chunkExp = Math.min(remaining, 32767);
            world.spawn(loc, ExperienceOrb.class, orb -> orb.setExperience(chunkExp));
            remaining -= chunkExp;
        }
    }

    private int expNeededForLevel(int level) {
        if (level <= 16) {
            return level * level + 6 * level;
        } else if (level <= 31) {
            return (int) (2.5 * level * level - 40.5 * level + 360);
        } else {
            return (int) (4.5 * level * level - 162.5 * level + 2220);
        }
    }

    // 5. 플레이어 사망 시 보유한 모든 레벨 경험치 드롭
    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        int totalExp = getPlayerTotalExperience(player);
        event.setKeepLevel(false);
        event.setNewExp(0);
        event.setNewTotalExp(0);
        event.setDroppedExp(Math.max(0, totalExp));
    }

    private int getPlayerTotalExperience(Player player) {
        int level = player.getLevel();
        float progress = player.getExp();
        int baseExp = expNeededForLevel(level);
        int currentLevelCap = expToNextLevel(level);
        return baseExp + Math.round(currentLevelCap * progress);
    }

    private int expToNextLevel(int level) {
        if (level >= 30) {
            return 112 + (level - 30) * 9;
        } else if (level >= 15) {
            return 37 + (level - 15) * 5;
        } else {
            return 7 + level * 2;
        }
    }

    // 6. 드래곤 알 파괴 시 텔레포트 대신 인벤토리로 직행
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDragonEggBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.DRAGON_EGG) {
            return;
        }
        event.setCancelled(true);
        event.setDropItems(false);
        block.setType(Material.AIR);

        Player player = event.getPlayer();
        ItemStack eggItem = new ItemStack(Material.DRAGON_EGG, 1);
        HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(eggItem);
        for (ItemStack leftover : overflow.values()) {
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), leftover);
        }
        player.sendMessage(Component.text("드래곤 알을 획득했습니다!", NamedTextColor.LIGHT_PURPLE));
    }

    // 7. 활로 몹을 맞출 때 '띵' 소리 재생
    @EventHandler(ignoreCancelled = true)
    public void onArrowHitMob(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) {
            return;
        }
        if (!(arrow.getShooter() instanceof Player shooter)) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity) || event.getEntity() instanceof Player) {
            return;
        }
        shooter.playSound(shooter.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
    }

    // 8. 이스터에그: 책장 0개 마법부여대에서 곡괭이 인챈트 시 '재련' 부여
    // (행운과 호환, 섬세한 손길과 비호환 — 섬세한 손길이 있으면 재련 미부여, 재련 부여 시 섬세한 손길 제거)
    @EventHandler(ignoreCancelled = true)
    public void onEnchantPickaxeWithoutBookshelves(EnchantItemEvent event) {
        ItemStack item = event.getItem();
        if (!item.getType().name().endsWith("_PICKAXE")) {
            return;
        }
        if (countNearbyBookshelves(event.getEnchantBlock().getLocation()) > 0) {
            return;
        }

        // 섬세한 손길이 이미 붙어있거나 이번 인챈트에 포함되면 재련과 비호환이므로 부여하지 않음
        if (item.getEnchantmentLevel(Enchantment.SILK_TOUCH) > 0
                || event.getEnchantsToAdd().containsKey(Enchantment.SILK_TOUCH)) {
            return;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.removeEnchant(Enchantment.SILK_TOUCH);
        meta.getPersistentDataContainer().set(smeltingEggKey, PersistentDataType.BYTE, (byte) 1);

        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        Component smeltingLore = Component.text("재련", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false);
        if (!lore.contains(smeltingLore)) {
            lore.add(smeltingLore);
        }
        meta.lore(lore);
        item.setItemMeta(meta);
    }

    private int countNearbyBookshelves(Location center) {
        World world = center.getWorld();
        if (world == null) {
            return 0;
        }
        int count = 0;
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();

        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    if (world.getBlockAt(bx + dx, by + dy, bz + dz).getType() == Material.BOOKSHELF) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    // 9. '재련' 곡괭이로 구워야 하는 광석 채광 시 주괴로 드롭 (행운 적용, 섬세한 손길 비호환)
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmeltingPickaxeBreakOre(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (!tool.getType().name().endsWith("_PICKAXE") || !hasSmeltingEgg(tool)) {
            return;
        }
        // 섬세한 손길과 호환되지 않으므로 섬세한 손길이 있으면 재련 발동 안 함
        if (tool.getEnchantmentLevel(Enchantment.SILK_TOUCH) > 0) {
            return;
        }

        Material smelted = getSmeltedDrop(event.getBlock().getType());
        if (smelted != null) {
            event.setDropItems(false);
            event.getBlock().setType(Material.AIR);

            int fortuneLevel = tool.getEnchantmentLevel(Enchantment.FORTUNE);
            int dropAmount = calculateFortuneDrop(fortuneLevel);

            Location dropLoc = event.getBlock().getLocation().add(0.5, 0.5, 0.5);
            event.getBlock().getWorld().dropItemNaturally(dropLoc, new ItemStack(smelted, dropAmount));
        }
    }

    private int calculateFortuneDrop(int fortuneLevel) {
        if (fortuneLevel <= 0) {
            return 1;
        }
        // 바닐라 행운 드롭 배율 근사: 최대 (fortuneLevel + 1)배까지 증가
        int bonus = java.util.concurrent.ThreadLocalRandom.current().nextInt(fortuneLevel + 1);
        return 1 + bonus;
    }

    private boolean hasSmeltingEgg(ItemStack tool) {
        ItemMeta meta = tool.getItemMeta();
        if (meta == null) {
            return false;
        }
        Byte flag = meta.getPersistentDataContainer().get(smeltingEggKey, PersistentDataType.BYTE);
        return flag != null && flag == (byte) 1;
    }

    private Material getSmeltedDrop(Material blockType) {
        return switch (blockType) {
            case IRON_ORE, DEEPSLATE_IRON_ORE, RAW_IRON_BLOCK -> Material.IRON_INGOT;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE, RAW_GOLD_BLOCK -> Material.GOLD_INGOT;
            case ANCIENT_DEBRIS -> Material.NETHERITE_INGOT;
            default -> null;
        };
    }
}
