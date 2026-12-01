package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.support.Cooldowner;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.lang.reflect.*;
import java.util.*;

public final class SeasonWeaponsTest {
    private final JavaPlugin harness;

    public SeasonWeaponsTest(JavaPlugin harness) {
        this.harness = harness;
    }

    java.util.logging.Logger getLogger() {
        return harness.getLogger();
    }

    static final List<NativePlayer> players = new ArrayList<>();

    static Class<?> type(String name) throws Exception {
        return Class.forName(name);
    }

    static Field field(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    static Object field(Object o, String name) throws Exception {
        return field(o.getClass(), name).get(o);
    }

    static void check(boolean value, String why) {
        if (!value) throw new AssertionError(why);
        checks++;
    }

    static int checks;
    int age;
    SeasonWeapons module;
    List<Bat> spawnedBats = List.of();
    NativePlayer owner, target;
    Location origin;
    World world;
    long time;

    void click(Player player) {
        module.interact(
                new PlayerInteractEvent(
                        player,
                        Action.RIGHT_CLICK_AIR,
                        player.getInventory().getItemInMainHand(),
                        null,
                        BlockFace.SELF,
                        EquipmentSlot.HAND));
    }

    List<ItemDisplay> veilPanels() {
        return world.getEntitiesByClass(ItemDisplay.class).stream()
                .filter(entity -> entity.getPersistentDataContainer().has(BlindVeil.MARKER))
                .toList();
    }

    void blindTarget(int duration) throws Exception {
        // Short tests exercise cleanup independently of the configured transition length.
        module.blade.config().set("visuals.blind-veil.close-ticks", duration < 12 ? 0 : 12);
        module.blade.config().set("visuals.blind-veil.open-ticks", duration < 12 ? 0 : 16);
        module.blade.config().set("blindness.duration-ticks", duration);
        Method blind = SeasonWeapons.class.getDeclaredMethod("blind", LivingEntity.class);
        blind.setAccessible(true);
        blind.invoke(module, target.player);
    }

    void fire() throws Exception {
        owner.swapHands();
    }

    public void onEnable() {
        Bukkit.getScheduler()
                .runTaskTimer(
                        harness,
                        () -> {
                            try {
                                phase(++age);
                            } catch (Throwable e) {
                                getLogger().severe("STANDALONE_SEASON_FAIL " + e);
                                e.printStackTrace();
                                try {
                                    close();
                                } finally {
                                    Bukkit.shutdown();
                                }
                            }
                        },
                        40,
                        1);
    }

    void close() {
        try {
            if (module != null) SeasonWeapons.disable();
            for (Bat bat : spawnedBats) bat.remove();
            for (NativePlayer p : players) p.close();
            if (world != null) world.removePluginChunkTickets(harness);
        } catch (Exception e) {
            throw new IllegalStateException("Test fixture cleanup failed", e);
        }
    }

    void phase(int age) throws Exception {
        if (age == 1) {
            int previousFrame = 0;
            for (int i = 0; i < 12; i++) {
                int f = BlindVeil.animationFrame(i, 188 - i, 12, 16, 0);
                check(f >= previousFrame && f <= 24, "eye closes monotonically");
                previousFrame = f;
            }
            for (int i = 12; i < 172; i++)
                check(BlindVeil.animationFrame(i, 188 - i, 12, 16, 0) == 24,
                        "eye stays fully closed for 160 ticks");
            previousFrame = 24;
            for (int i = 172; i < 188; i++) {
                int f = BlindVeil.animationFrame(i, 188 - i, 12, 16, 0);
                check(f <= previousFrame && f >= 0, "eye opens monotonically");
                previousFrame = f;
            }
            check(previousFrame == 0, "last opening frame is transparent");

            var previous = new org.bukkit.configuration.file.YamlConfiguration();
            previous.set("blindness.duration-ticks", 80);
            previous.set("visuals.blind-veil.model", "bloodlegendary:blind_veil");
            previous.set("shadow.duration-ticks", 40);
            previous.set("visuals.bats.duration-ticks", 30);
            check(SeasonWeapons.migrateVeil(previous), "previous stock veil migrates");
            check(previous.getInt("blindness.duration-ticks") == 100,
                    "previous stock duration becomes five daytime seconds");
            check(previous.getInt("shadow.duration-ticks") == 100, "old shadow default upgrades to five seconds");
            check(!previous.isSet("visuals.bats.duration-ticks"), "obsolete bat removal timer is retired");
            check(previous.getString("visuals.blind-veil.model").equals("runeslegendary:night_blackout"),
                    "previous veil receives opaque model");
            check(!SeasonWeapons.migrateVeil(previous), "veil migration is idempotent");
            previous.set("blindness.duration-ticks", 110);
            previous.set("visuals.blind-veil.model", "custom:veil");
            check(!SeasonWeapons.migrateVeil(previous)
                            && previous.getInt("blindness.duration-ticks") == 110
                            && previous.getString("visuals.blind-veil.model").equals("custom:veil"),
                    "custom veil configuration survives migration");

            var plugin = Bukkit.getPluginManager().getPlugin("LegendaryWeaponsVL");
            check(plugin != null && plugin.isEnabled(), "main plugin enabled");
            module = (SeasonWeapons) field(SeasonWeapons.class, "instance").get(null);
            check(module != null, "season module enabled");
            for (int i = 0; i < 200; i++) {
                Vector start = new Vector(Math.sin(i), Math.cos(i), .3).normalize(),
                        want = new Vector(-start.getX(), -start.getY(), -start.getZ());
                Vector moved = GungnirFlight.steer(start, want, Math.toRadians(6));
                check(Math.abs(moved.length() - 1) < .00001, "unit homing direction");
                check(moved.angle(start) <= Math.toRadians(6) + .0001, "bounded homing turn");
            }
            world = Bukkit.getWorlds().getFirst();
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            world.setFullTime(6000);
            world.setPVP(true);
            world.getPersistentDataContainer()
                    .remove(new NamespacedKey("legendaryweaponsvl", "night_ready_at"));
            time = world.getFullTime();
            origin = world.getSpawnLocation().clone();
            origin.setY(80);
            origin.setYaw(0);
            origin.setPitch(0);
            origin.getChunk().load();
            // Native fixtures do not send client chunk acknowledgements; hold their test arena.
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++)
                    world.addPluginChunkTicket(
                            (origin.getBlockX() >> 4) + x, (origin.getBlockZ() >> 4) + z, harness);
            owner = new NativePlayer(world, "SeasonOwner", origin.getX(), 80, origin.getZ());
            target = new NativePlayer(world, "SeasonTarget", origin.getX(), 80, origin.getZ() + 4);
            for (NativePlayer p : players) {
                p.player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(100);
                p.player.setHealth(100);
            }
            for (int x = 12; x <= 18; x++)
                for (int y = 78; y <= 84; y++)
                    for (int z = 0; z <= 6; z++)
                        world.getBlockAt(origin.getBlockX() + x, y, origin.getBlockZ() + z)
                                .setType(x == 12 || x == 18 || y == 78 || y == 84 || z == 0 || z == 6
                                        ? Material.STONE : Material.AIR, false);
            ItemStack blade = module.blade.getItem(), spear = module.spear.getItem();
            check(
                    module.blade.isItem(blade)
                            && !module.blade.isItem(new ItemStack(Material.NETHERITE_SWORD)),
                    "stable item identity");
            check(
                    spear.getType() == Material.NETHERITE_SPEAR
                            && spear.getEnchantmentLevel(
                                            org.bukkit.Registry.ENCHANTMENT.get(
                                                    NamespacedKey.minecraft("lunge")))
                                    == 3,
                    "native spear and Lunge III");
            check(
                    blade.getItemMeta().isUnbreakable() && spear.getItemMeta().isUnbreakable(),
                    "unbreakable items");
            check(
                    blade.getItemMeta().lore().toString().contains("ПКМ"),
                    "ability buttons in styled lore");
            module.blade.config().set("night.duration-ticks", 40);
            module.blade.config().set("night.cooldown-ticks", 6000);
            module.blade.config().set("night.server-cooldown-ticks", 6000);
            owner.player.getInventory().setItemInMainHand(blade);
            owner.player.setSneaking(true);
            click(owner.player);
            check(world.getTime() == 14000, "global night starts");
        }
        if (age == 8) {
            var mob = world.spawn(origin.clone().add(0, 0, 2), Zombie.class, zombie -> zombie.setAI(false));
            var bat = world.spawn(owner.player.getEyeLocation().add(0, -.2, 1.5), Bat.class,
                    entity -> entity.setAI(false));
            GameMode previousMode = target.player.getGameMode();
            try {
                check(module.enemy(owner.player, mob) && module.enemy(owner.player, bat),
                        "ordinary mobs remain valid direct-hit targets");
                check(GungnirFlight.findTarget(module, owner.player) == target.player,
                        "homing chooses a player even when a mob and bat are closer");
                target.player.setGameMode(GameMode.CREATIVE);
                check(GungnirFlight.findTarget(module, owner.player) == null,
                        "homing ignores mobs and creative players when no valid player remains");
                target.player.setGameMode(GameMode.SPECTATOR);
                check(GungnirFlight.findTarget(module, owner.player) == null,
                        "homing ignores spectators and never falls back to wildlife");
            } finally {
                target.player.setGameMode(previousMode);
                mob.remove();
                bat.remove();
            }

            var meta = owner.player.getInventory().getItemInMainHand().getItemMeta();
            check(meta.getItemModel().asString().endsWith("night_blade"), "night model selected");
            check(
                    meta.getAttributeModifiers(Attribute.ATTACK_DAMAGE).stream()
                            .anyMatch(m -> Math.abs(m.getAmount() - 7.5) < .001),
                    "night damage buff");
            check(
                    meta.getAttributeModifiers(Attribute.MOVEMENT_SPEED).stream()
                            .anyMatch(m -> Math.abs(m.getAmount() - .30) < .0001),
                    "nighttime grants exactly thirty percent movement");
            check(BlindVeil.duration(module.blade, world) == 188, "nighttime veil holds for eight seconds");
            check(meta.getEnchantLevel(Registry.ENCHANTMENT.get(NamespacedKey.minecraft("sharpness"))) == 11,
                    "blade has real Sharpness XI");
            check(!meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS), "Sharpness XI is visible");
            check(!owner.player.hasPotionEffect(PotionEffectType.SPEED), "night passive does not apply Speed III");
            module.blade.config().set("slowness.chance", 1.0);
            var strike = new org.bukkit.event.entity.EntityDamageByEntityEvent(owner.player, target.player,
                    org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1);
            module.nightStrike(strike);
            var slow = target.player.getPotionEffect(PotionEffectType.SLOWNESS);
            check(slow != null && slow.getAmplifier() == 0 && slow.getDuration() == 40,
                    "successful nighttime proc gives Slowness I for two seconds");
            target.player.removePotionEffect(PotionEffectType.SLOWNESS);
            module.blade.config().set("slowness.chance", 0.0);
            module.nightStrike(strike);
            check(!target.player.hasPotionEffect(PotionEffectType.SLOWNESS), "zero chance never applies slowness");
            module.blade.config().set("slowness.chance", .30);
            target.player.getInventory().setItemInMainHand(module.blade.getItem());
            target.player.setSneaking(true);
            click(target.player);
            check(world.getTime() == 14000, "second player cannot restart server night");
        }
        if (age == 48) {
            var nightBats = world.getEntitiesByClass(Bat.class);
            check(nightBats.size() == 6, "night-call bats remain beyond the former removal timer");
            for (Bat bat : nightBats) bat.remove();

            var cave = new Location(world, origin.getBlockX() + 15.5, 80, origin.getBlockZ() + 3.5);
            check(!NightCycle.night(world), "daytime cave does not count as nighttime");
            world.getBlockAt(cave).setType(Material.SEA_LANTERN, true);
            var heldModifiers = owner.player.getInventory().getItemInMainHand().getItemMeta()
                    .getAttributeModifiers(Attribute.MOVEMENT_SPEED);
            check(heldModifiers != null && heldModifiers.stream().anyMatch(m -> Math.abs(m.getAmount()) < .001
                            && m.getSlotGroup() == EquipmentSlotGroup.MAINHAND),
                    "daytime blade grants no movement bonus");
            check(!owner.player.getInventory().getItemInMainHand().getItemMeta().lore().toString().contains("15%"),
                    "retired permanent movement bonus is absent from lore");

            check(world.getFullTime() == time, "original frozen daylight time restored");
            check(
                    owner.player.getAttribute(Attribute.MOVEMENT_SPEED).getModifiers().stream()
                            .noneMatch(m -> m.getKey().equals(SeasonWeapons.MOVEMENT)),
                    "night speed removed");
            check(
                    owner.player
                            .getInventory()
                            .getItemInMainHand()
                            .getItemMeta()
                            .getItemModel()
                            .asString()
                            .endsWith("night_blade_day"),
                    "day model restored");
            check(BlindVeil.duration(module.blade, world) == 128, "daytime veil holds for five seconds");
            module.blade.config().set("slowness.chance", 1.0);
            module.nightStrike(new org.bukkit.event.entity.EntityDamageByEntityEvent(owner.player, target.player,
                    org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1));
            check(!target.player.hasPotionEffect(PotionEffectType.SLOWNESS), "daytime hit cannot proc nighttime slowness");
            module.blade.config().set("slowness.chance", .30);
            owner.player.setSneaking(false);
            click(owner.player);
            check(
                    target.player.hasPotionEffect(PotionEffectType.BLINDNESS),
                    "blindness reaches visible enemy");
            var cd = (Cooldowner) field(module, "blindCooldown");
            check(
                    cd.remaining(owner.player, owner.player.getInventory().getItemInMainHand()) / 50
                            > 0,
                    "blindness player cooldown");
        }
        if (age == 50) {
            check(!target.player.canSee(owner.player), "Shadow Blade conceals wielder and armor");
            check(owner.player.hasPotionEffect(PotionEffectType.INVISIBILITY)
                            && owner.player.getPotionEffect(PotionEffectType.SPEED).getAmplifier() == 2,
                    "activation grants the real Shadow Blade potion pair");
            spawnedBats = new ArrayList<>(world.getEntitiesByClass(Bat.class));
            check(spawnedBats.size() == 6, "activation spawns six vanilla bats");
            check(spawnedBats.stream().allMatch(b -> b.hasAI() && b.hasGravity()
                            && !b.isInvulnerable() && !b.isSilent() && b.isCollidable()),
                    "bats retain vanilla AI, gravity, sound and damage");
            check(spawnedBats.stream().allMatch(b -> b.getPersistentDataContainer().isEmpty()),
                    "bats have no plugin control tags");
            // Keep independent spear-targeting scenarios clear of vanilla wildlife.
            Location batArea = origin.clone().add(32, 10, 0);
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++)
                    world.addPluginChunkTicket(batArea.getChunk().getX() + x,
                            batArea.getChunk().getZ() + z, harness);
            for (Bat bat : spawnedBats) bat.teleport(batArea);

            check(
                    module.blindVeils.size() == 1 && veilPanels().size() == 6,
                    "one private veil surrounds victim: tracked="
                            + module.blindVeils.size()
                            + " panels="
                            + veilPanels().size()
                            + " blind="
                            + target.player.hasPotionEffect(PotionEffectType.BLINDNESS));
            for (ItemDisplay panel : veilPanels()) {
                check(
                        !panel.isVisibleByDefault() && !owner.player.canSee(panel),
                        "veil is hidden from attacker");
                check(target.player.canSee(panel), "victim can see veil");
                check(!panel.isPersistent(), "veil is never saved in world");
                check(panel.getTransformation().getScale().x == 0,
                        "world panels do not obscure the closing eye aperture");
                check(panel.getInterpolationDuration() == 0, "blackout cannot fade to a gap");
                check(
                        panel.getItemStack()
                                .getItemMeta()
                                .getItemModel()
                                .asString()
                                .equals("runeslegendary:night_blackout"),
                        "uses supplied resource-pack veil");
            }
            check(target.player.getInventory().getHelmet() == null
                            || target.player.getInventory().getHelmet().getType().isAir(),
                    "client mask never creates a real helmet");
            var animated = module.blindVeils.get(target.player.getUniqueId());
            for (int i = 0; i < 12; i++) check(animated.update(), "closing animation stays active");
            check(!target.player.hasPotionEffect(PotionEffectType.WEAKNESS),
                    "veil does not apply the removed weakness debuff");
            check(target.player.hasPotionEffect(PotionEffectType.DARKNESS), "closed eye grants Darkness");
            check(target.player.getPotionEffect(PotionEffectType.DARKNESS).getDuration() >= 90 && target.player.getPotionEffect(PotionEffectType.DARKNESS).getDuration() <= 100,
                    "daytime darkness lasts five closed-eye seconds");
            for (ItemDisplay panel : veilPanels())
                check(panel.getTransformation().getScale().x > 2.5f, "closed eye has no world seams");
            int duration = target.player.getPotionEffect(PotionEffectType.BLINDNESS).getDuration();
            check(duration >= 123 && duration <= 128, "five-second daytime hold plus closing and opening");
            var current = module.blindVeils.get(target.player.getUniqueId());
            blindTarget(80);
            check(
                    module.blindVeils.get(target.player.getUniqueId()) == current
                            && veilPanels().size() == 6,
                    "repeat blindness refreshes instead of duplicating displays");
            Location look = target.player.getLocation().clone();
            look.setYaw(175);
            look.setPitch(85);
            target.player.teleport(look);
        }
        if (age == 52) {
            @SuppressWarnings("unchecked")
            var outbound = (java.util.Queue<Object>) target.channel.getClass()
                    .getMethod("outboundMessages").invoke(target.channel);
            boolean blackoutTitle = false, cameraPacket = false;
            for (Object packet : outbound) {
                if (packet.getClass().getSimpleName().equals("ClientboundSetEquipmentPacket")) cameraPacket = true;
                if (!packet.getClass().getSimpleName().equals("ClientboundSetTitleTextPacket")) continue;
                for (Method method : packet.getClass().getMethods()) {
                    if (method.getParameterCount() == 0
                            && method.getReturnType().getName().equals("net.minecraft.network.chat.Component")) {
                        Object text = method.invoke(packet);
                        String value = (String) type("net.minecraft.network.chat.Component")
                                .getMethod("getString").invoke(text);
                        if (value.equals("\uDB80\uDC01")) blackoutTitle = true;
                    }
                }
            }
            check(cameraPacket, "victim receives screen-sized camera overlay");
            check(blackoutTitle, "victim receives full-screen blackout title packet");
            for (ItemDisplay panel : veilPanels())
                check(
                        Math.abs(
                                        panel.getLocation()
                                                        .distanceSquared(
                                                                target.player.getEyeLocation())
                                                - 1.25 * 1.25)
                                < .001,
                        "camera turn preserves surrounding veil position");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            Location look = target.player.getLocation().clone();
            look.setYaw(0);
            look.setPitch(0);
            target.player.teleport(look);
        }
        if (age == 54) {
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "removing blindness removes all veil displays");
        }
        if (age == 55) {
            ItemStack legacy = module.spear.getItem();
            var legacyMeta = legacy.getItemMeta();
            legacyMeta.getPersistentDataContainer().remove(SeasonItem.ID);
            legacyMeta
                    .getPersistentDataContainer()
                    .set(
                            new NamespacedKey("test", "retained"),
                            org.bukkit.persistence.PersistentDataType.STRING,
                            "preserved");
            legacy.setItemMeta(legacyMeta);
            owner.player.getInventory().setItemInMainHand(legacy);
            owner.player.getInventory().setItemInOffHand(new ItemStack(Material.SHIELD));
            owner.player.setSneaking(false);
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            fire();
            check(
                    module.flights.size() == 1,
                    "homing spear launches from native F packet with repaired identity");
            check(
                    owner.player.getInventory().getItemInMainHand().getType().isAir(),
                    "actual spear leaves main hand during flight");
            byte[] inFlight =
                    owner.player
                            .getPersistentDataContainer()
                            .get(
                                    new NamespacedKey("legendaryweaponsvl", "gungnir_in_flight"),
                                    org.bukkit.persistence.PersistentDataType.BYTE_ARRAY);
            check(inFlight != null, "original spear has saved recovery record");
            var repaired =
                    dev.vaileks.runeslegendaryv.compat.ServerCompat.deserializeBytes(inFlight)
                            .getItemMeta();
            check(
                    repaired.getPersistentDataContainer()
                            .has(SeasonItem.ID, org.bukkit.persistence.PersistentDataType.STRING),
                    "missing weapon identity is restored");
            check(
                    "preserved"
                            .equals(
                                    repaired.getPersistentDataContainer()
                                            .get(
                                                    new NamespacedKey("test", "retained"),
                                                    org.bukkit.persistence.PersistentDataType
                                                            .STRING)),
                    "identity repair preserves unrelated item data");
            check(
                    owner.player.getInventory().getItemInOffHand().getType() == Material.SHIELD,
                    "native F does not swap occupied offhand");
            fire();
            check(module.flights.size() == 1, "cooldown prevents repeat flight");
        }
        if (age == 64) {
            check(!NightCycle.night(world), "illumination and cave location do not create nighttime");

            check(
                    java.util.Arrays.stream(owner.player.getInventory().getStorageContents())
                                    .filter(item -> module.spear.isItem(item))
                                    .count()
                            == 1,
                    "homing spear returns after impact without overwriting swapped shield");
            check(!module.returning.pending(owner.player), "return clears saved item record");
            check(target.player.getHealth() < 100, "homing spear deals real damage");
            check(
                    module.freezeImmunity.containsKey(target.player.getUniqueId()),
                    "homing spear freezes victim");
            Location at = target.player.getLocation();
            var move = new PlayerMoveEvent(target.player, at, at.clone().add(1, 0, 0));
            Bukkit.getPluginManager().callEvent(move);
            check(move.getTo().distanceSquared(at) < .001, "freeze blocks movement");
            var cancelledMove =
                    new PlayerMoveEvent(
                            target.player, at.clone().add(.3, 0, 0), at.clone().add(1, 0, 0));
            cancelledMove.setCancelled(true);
            Bukkit.getPluginManager().callEvent(cancelledMove);
            check(
                    cancelledMove.isCancelled()
                            && cancelledMove.getFrom().distanceSquared(at) < .001
                            && cancelledMove.getTo().distanceSquared(at) < .001,
                    "cancelled walking also restores frozen anchor rather than cached position");
            var jump =
                    new com.destroystokyo.paper.event.player.PlayerJumpEvent(
                            target.player, at, at.clone().add(0, .42, 0));
            Bukkit.getPluginManager().callEvent(jump);
            check(
                    jump.isCancelled() && jump.getFrom().distanceSquared(at) < .001,
                    "full freeze cancels jumping at frozen anchor");
            var velocity = new PlayerVelocityEvent(target.player, new Vector(2, 2, 2));
            Bukkit.getPluginManager().callEvent(velocity);
            check(
                    velocity.isCancelled() && velocity.getVelocity().lengthSquared() == 0,
                    "full freeze cancels launch velocity");
            var mount = new org.bukkit.event.entity.EntityMountEvent(target.player, owner.player);
            Bukkit.getPluginManager().callEvent(mount);
            check(mount.isCancelled(), "full freeze blocks mounting an escape vehicle");
            check(
                    !target.player.teleport(
                            at.clone().add(3, 0, 0), PlayerTeleportEvent.TeleportCause.ENDER_PEARL),
                    "frozen victim cannot escape by pearl teleport");
            int deadline =
                    (Integer)
                            ((Map<?, ?>) field(module, "frozenUntil"))
                                    .get(target.player.getUniqueId());
            Object lock =
                    ((Map<?, ?>) field(module.locks, "locks")).get(target.player.getUniqueId());
            check(
                    (Long) field(lock, "until") == deadline * 50L,
                    "movement lock and ice use identical server tick deadline");
            var moves = new java.util.concurrent.atomic.AtomicInteger();
            org.bukkit.event.Listener movementProbe = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            PlayerMoveEvent.class,
                            movementProbe,
                            org.bukkit.event.EventPriority.MONITOR,
                            (listener, event) -> {
                                if (((PlayerMoveEvent) event).getPlayer() == target.player)
                                    moves.incrementAndGet();
                            },
                            harness);
            target.moveTo(at.clone().add(.3, 0, 0));
            org.bukkit.event.HandlerList.unregisterAll(movementProbe);
            check(moves.get() > 0, "native movement packet reaches movement handlers");
            check(
                    target.player.getLocation().distanceSquared(at) < .001,
                    "native walking packet cannot leave frozen position");
            org.bukkit.event.Listener cancelWalking = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            PlayerMoveEvent.class,
                            cancelWalking,
                            org.bukkit.event.EventPriority.LOWEST,
                            (listener, event) -> {
                                if (((PlayerMoveEvent) event).getPlayer() == target.player)
                                    ((PlayerMoveEvent) event).setCancelled(true);
                            },
                            harness);
            target.moveTo(at.clone().add(.6, 0, 0));
            org.bukkit.event.HandlerList.unregisterAll(cancelWalking);
            check(
                    target.player.getLocation().distanceSquared(at) < .001,
                    "native cancelled walking cannot restore cached position outside ice");
            target.handle
                    .getClass()
                    .getMethod("setOnGround", boolean.class)
                    .invoke(target.handle, true);
            target.moveTo(at.clone().add(0, .42, 0));
            check(
                    target.player.getLocation().distanceSquared(at) < .001,
                    "native jump packet cannot leave frozen position");
            check(!module.effects.isEmpty(), "ice visual effect created");
            check(
                    world.getEntitiesByClass(org.bukkit.entity.BlockDisplay.class).stream()
                            .anyMatch(
                                    block ->
                                            block.getBlock().getMaterial() == Material.ICE
                                                    && block.getTransformation().getScale().y
                                                            > 1.8f),
                    "same full ice shell as frost sword encloses victim");
            var attack =
                    new org.bukkit.event.entity.EntityDamageByEntityEvent(
                            target.player,
                            owner.player,
                            org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                            2);
            module.frozenAttack(attack);
            check(attack.isCancelled(), "fully frozen victim cannot attack");
        }
        if (age == 100) {
            check(!target.player.canSee(owner.player) && !module.shadows.isEmpty(),
                    "Shadow Blade lasts beyond the previous two-second duration");
            check(spawnedBats.stream().allMatch(Bat::isValid),
                    "vanilla bats remain after the old cosmetic timeout");
        }
        if (age == 160) {
            check(target.player.canSee(owner.player) && module.shadows.isEmpty(),
                    "wielder is visible after five seconds");
            check(spawnedBats.stream().allMatch(Bat::isValid),
                    "bats remain after Shadow Blade ends");
            // These are real vanilla mobs; remove only the test fixtures before homing tests.
            for (Bat bat : spawnedBats) bat.remove();
            spawnedBats = List.of();
        }
        if (age == 105) {
            check(module.flights.isEmpty(), "hit projectile removed");
            owner.player.getInventory().clear();
            var cooldown = (Cooldowner) field(module, "throwCooldown");
            cooldown.clear(owner.player, owner.player.getInventory().getItemInMainHand());
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
            owner.player.setSneaking(false);
            org.bukkit.event.Listener preventCrouching = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            org.bukkit.event.player.PlayerToggleSneakEvent.class,
                            preventCrouching,
                            org.bukkit.event.EventPriority.HIGHEST,
                            (listener, event) ->
                                    ((org.bukkit.event.player.PlayerToggleSneakEvent) event)
                                            .setCancelled(true),
                            harness);
            owner.sneakInput(true);
            org.bukkit.event.HandlerList.unregisterAll(preventCrouching);
            check(!owner.player.isSneaking(), "server crouching can differ from held Shift");
            check(owner.player.getCurrentInput().isSneak(), "native input reports held Shift");
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            module.freezeImmunity.clear();
            fire();
            check(module.flights.isEmpty(), "charged throw has windup");
        }
        if (age == 145) {
            check(
                    module.spear.isItem(owner.player.getInventory().getItemInMainHand()),
                    "charged spear returns to inventory");
            returnCases();
            freezeClockCases();
            check(
                    target.player.getHealth() <= 82.01,
                    "charged direct hit uses full configured damage");
            check(
                    module.freezeImmunity.containsKey(target.player.getUniqueId()),
                    "charged throw freezes target");
            target.player.setGameMode(GameMode.CREATIVE);
            double health = target.player.getHealth();
            module.hit(owner.player, target.player, 50, 100);
            check(target.player.getHealth() == health, "creative target immune");
            target.player.setGameMode(GameMode.SURVIVAL);
            module.spear.config().set("homing.speed", Double.NaN);
            check(
                    module.spear.number("homing.speed", 1.8, .2, 8) == 1.8,
                    "nonfinite configuration bounded");
        }
        if (age == 150) {
            var cooldown = (Cooldowner) field(module, "throwCooldown");
            cooldown.clear(owner.player, owner.player.getInventory().getItemInMainHand());
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
            owner.sneakInput(false);
            owner.player.setSneaking(true);
            check(
                    !owner.player.getCurrentInput().isSneak() && owner.player.isSneaking(),
                    "server crouching is recognized without client input flag");
            fire();
            check(
                    module.flights.isEmpty()
                            && ((Map<?, ?>) field(module, "charges"))
                                    .containsKey(owner.player.getUniqueId()),
                    "crouching F selects charged windup regardless of input flag");
            module.world(new PlayerChangedWorldEvent(owner.player, world));
            cooldown.clear(owner.player, owner.player.getInventory().getItemInMainHand());
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
            owner.player.setSneaking(false);
            org.bukkit.event.Listener cancellation = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            PlayerSwapHandItemsEvent.class,
                            cancellation,
                            org.bukkit.event.EventPriority.LOWEST,
                            (listener, event) ->
                                    ((PlayerSwapHandItemsEvent) event).setCancelled(true),
                            harness);
            fire();
            check(module.flights.isEmpty(), "cancelled native F cannot launch a spear");
            check(
                    cooldown.remaining(
                                            owner.player,
                                            owner.player.getInventory().getItemInMainHand())
                                    / 50
                            <= 0,
                    "cancelled native F does not spend cooldown");
            org.bukkit.event.HandlerList.unregisterAll(cancellation);
            fire();
            check(module.flights.size() == 1, "native F recovers after blocker is removed");
        }
        if (age == 205) {
            target.player.setNoDamageTicks(0);
            target.player.setHealth(100);
            module.freezeImmunity.clear();
            owner.sneakInput(false);
            org.bukkit.event.Listener cancellation = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            org.bukkit.event.entity.EntityDamageEvent.class,
                            cancellation,
                            org.bukkit.event.EventPriority.HIGHEST,
                            (listener, event) -> {
                                if (((org.bukkit.event.entity.EntityDamageEvent) event).getEntity()
                                        == target.player)
                                    ((org.bukkit.event.Cancellable) event).setCancelled(true);
                            },
                            harness);
            module.hit(owner.player, target.player, 18, 60);
            check(
                    target.player.getHealth() == 100
                            && !module.freezeImmunity.containsKey(target.player.getUniqueId()),
                    "cancelled damage cannot apply freeze");
            org.bukkit.event.HandlerList.unregisterAll(cancellation);
            for (var effect : target.player.getActivePotionEffects())
                target.player.removePotionEffect(effect.getType());
            target.player.setHealth(1);
            target.player.setNoDamageTicks(0);
            target.player.getInventory().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            module.hit(owner.player, target.player, 50, 60);
            check(
                    !target.player.isDead() && target.player.getHealth() > 0,
                    "lethal Gungnir respects vanilla totem");
            check(
                    target.player.getInventory().getItemInOffHand().getType().isAir(),
                    "lethal hit consumes totem");
            check(
                    !module.freezeImmunity.containsKey(target.player.getUniqueId()),
                    "resurrected target is not frozen");
        }
        if (age == 230) {
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            owner.player.teleport(origin);
            target.player.teleport(origin.clone().add(0, 0, 4));
            for (int y = 80; y <= 82; y++)
                world.getBlockAt(origin.getBlockX(), y, origin.getBlockZ() + 2)
                        .setType(Material.STONE);
            check(
                    GungnirFlight.findTarget(module, owner.player) == null,
                    "homing cannot lock through wall");
            module.flights.add(new GungnirFlight(module, owner.player, true));
        }
        if (age == 240) {
            check(target.player.getHealth() == 100, "charged area damage cannot cross wall");
            for (int y = 80; y <= 82; y++)
                world.getBlockAt(origin.getBlockX(), y, origin.getBlockZ() + 2)
                        .setType(Material.AIR);
            NightCycle cycle = new NightCycle();
            cycle.start(20, 14000, 0);
            cycle.unload(world);
            check(world.getFullTime() == time, "world unload restores original time");
            cycle.addWorld(world, 14000);
            check(world.getTime() == 14000, "reloaded world rejoins active night");
            world.setFullTime(9000);
            cycle.close();
            check(world.getFullTime() == 9000, "administrator time change takes precedence");
            world.setFullTime(time);
            stormCases();
        }
        if (age == 250) {
            var plugin = (dev.vaileks.runeslegendaryv.RunesLegendaryV) Bukkit.getPluginManager().getPlugin("LegendaryWeaponsVL");
            var extra = new NativePlayer(world, "ShadowOverlap", origin.getX() + 12, 80, origin.getZ() + 12);
            var gamble = plugin.gambleSword();
            int[] clock = {0};
            var shadow = new NightShadow(plugin, extra.player, 40, () -> clock[0]);
            extra.player.getInventory().setItemInMainHand(gamble.getItem());
            gamble.activate(extra.player, extra.player.getInventory().getItemInMainHand(),
                    dev.vaileks.runeslegendaryv.weapon.gamble.GamblePower.SHADOW);
            check(gamble.shadowActive(extra.player), "overlapping lucky-sword shadow is active");
            clock[0] = 40;
            shadow.update();
            check(!owner.player.canSee(extra.player), "night shadow expiry preserves lucky-sword concealment");
            gamble.quit(new PlayerQuitEvent(extra.player, net.kyori.adventure.text.Component.empty()));
            check(owner.player.canSee(extra.player), "last shadow lease restores visibility");
            clock[0] = 0;
            shadow = new NightShadow(plugin, extra.player, 40, () -> clock[0]);
            gamble.activate(extra.player, extra.player.getInventory().getItemInMainHand(),
                    dev.vaileks.runeslegendaryv.weapon.gamble.GamblePower.SHADOW);
            gamble.quit(new PlayerQuitEvent(extra.player, net.kyori.adventure.text.Component.empty()));
            check(!owner.player.canSee(extra.player), "lucky-sword expiry preserves night shadow");
            clock[0] = 40;
            shadow.update();
            check(owner.player.canSee(extra.player), "night shadow releases transferred viewers");
            extra.close();
            players.remove(extra);
            blindTarget(4);
            check(veilPanels().size() == 6, "short blindness creates veil");
        }
        if (age == 256) {
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "veil expires without lingering displays");
            module.blade.config().set("visuals.blind-veil.enabled", false);
            blindTarget(80);
            check(
                    target.player.hasPotionEffect(PotionEffectType.BLINDNESS)
                            && veilPanels().isEmpty(),
                    "configuration can disable only visual veil");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            module.blade.config().set("visuals.blind-veil.enabled", true);
            owner.sneakInput(false);
            org.bukkit.event.Listener cancellation = new org.bukkit.event.Listener() {};
            Bukkit.getPluginManager()
                    .registerEvent(
                            org.bukkit.event.entity.EntityPotionEffectEvent.class,
                            cancellation,
                            org.bukkit.event.EventPriority.HIGHEST,
                            (listener, event) -> {
                                if (((org.bukkit.event.entity.EntityPotionEffectEvent) event)
                                                .getEntity()
                                        == target.player)
                                    ((org.bukkit.event.Cancellable) event).setCancelled(true);
                            },
                            harness);
            blindTarget(80);
            check(
                    !target.player.hasPotionEffect(PotionEffectType.BLINDNESS)
                            && veilPanels().isEmpty(),
                    "cancelled blindness cannot create cosmetic veil");
            org.bukkit.event.HandlerList.unregisterAll(cancellation);
            target.player.addPotionEffect(
                    new org.bukkit.potion.PotionEffect(PotionEffectType.BLINDNESS, 200, 1));
            blindTarget(80);
            check(
                    veilPanels().isEmpty(),
                    "rejected weaker blindness cannot create veil for another effect");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
            check(veilPanels().size() == 6, "veil resumes after accepted blindness");
            target.player.setGameMode(GameMode.CREATIVE);
        }
        if (age == 258) {
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "creative mode clears veil");
            target.player.setGameMode(GameMode.SURVIVAL);
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
            module.quit(
                    new PlayerQuitEvent(target.player, net.kyori.adventure.text.Component.empty()));
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "quit handler removes veil immediately");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
            module.world(new PlayerChangedWorldEvent(target.player, world));
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "world change removes veil immediately");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
        }
        if (age == 260) {
            module.death(
                    new org.bukkit.event.entity.PlayerDeathEvent(
                            target.player,
                            org.bukkit.damage.DamageSource.builder(
                                            org.bukkit.damage.DamageType.GENERIC)
                                    .build(),
                            new ArrayList<>(),
                            0,
                            net.kyori.adventure.text.Component.empty(),
                            false));
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "death handler removes veil immediately");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
            veilPanels().getFirst().remove();
        }
        if (age == 262) {
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "lost panel closes entire veil without leftovers");
            target.player.removePotionEffect(PotionEffectType.BLINDNESS);
            blindTarget(80);
            check(veilPanels().size() == 6, "active veil exists before disable cleanup");
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
            ((Cooldowner) field(module, "throwCooldown"))
                    .clear(owner.player, owner.player.getInventory().getItemInMainHand());
            owner.sneakInput(false);
            fire();
            check(
                    module.returning.pending(owner.player)
                            && owner.player.getInventory().getItemInMainHand().getType().isAir(),
                    "spear is in flight before real plugin shutdown");
            Bukkit.getPluginManager()
                    .disablePlugin(Bukkit.getPluginManager().getPlugin("LegendaryWeaponsVL"));
            check(
                    module.spear.isItem(owner.player.getInventory().getItemInMainHand())
                            && !module.returning.pending(owner.player),
                    "real plugin shutdown returns in-flight original");
            check(
                    module.blindVeils.isEmpty() && veilPanels().isEmpty(),
                    "real plugin disable removes active veil");
            close();
            check(world.getFullTime() == time, "shutdown retains restored time");
            check(
                    world.getEntitiesByClass(ItemDisplay.class).stream()
                            .noneMatch(e -> !e.isPersistent()),
                    "no flight displays after disable");
            getLogger().info("STANDALONE_SEASON_PASS checks=" + checks);
            Bukkit.shutdown();
        }
    }

    void stormCases() throws Exception {
        Location arena = origin.clone().add(20, 0, 0);
        Location oldOwner = owner.player.getLocation(), oldTarget = target.player.getLocation();
        var blocks = new LinkedHashMap<org.bukkit.block.Block, org.bukkit.block.data.BlockData>();
        for (int x = -2; x <= 2; x++)
            for (int z = -1; z <= 15; z++) {
                var block = arena.clone().add(x, -1, z).getBlock();
                blocks.put(block, block.getBlockData());
                block.setType(Material.STONE);
            }
        try {
            owner.player.teleport(arena);
            target.player.teleport(arena.clone().add(0, 0, 4));
            target.player.setAbsorptionAmount(0);
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            target.player.removePotionEffect(PotionEffectType.SLOWNESS);
            var armor = target.player.getInventory().getArmorContents();
            target.player.getInventory().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
            target.player.damage(14, owner.player);
            double vanillaHealth = target.player.getHealth();
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            module.hit(owner.player, target.player, 14, 0);
            check(
                    Math.abs(target.player.getHealth() - vanillaHealth) < .001,
                    "spear retains native armor reduction instead of dealing pure damage");
            target.player.getInventory().setArmorContents(armor);
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            var charge = new StormCharge(owner.player, module.spear, 20);
            check(stormDisplays() == 6, "charge uses two rings and four orbiting shards");
            check(
                    owner.player
                                    .getAttribute(Attribute.MOVEMENT_SPEED)
                                    .getModifier(StormCharge.SLOW)
                            != null,
                    "charge slows its owner");
            charge.update();
            charge.close();
            charge.close();
            check(stormDisplays() == 0, "charge cleanup removes all displays exactly once");
            check(
                    owner.player
                                    .getAttribute(Attribute.MOVEMENT_SPEED)
                                    .getModifier(StormCharge.SLOW)
                            == null,
                    "charge cleanup restores movement");
            var struck = new HashSet<UUID>();
            var wave = new StormWave(module, owner.player, arena, new Vector(0, 0, 1), struck);
            for (int i = 0; i < 25; i++) wave.update();
            check(target.player.getHealth() < 100, "wave hits target ahead of impact");
            double health = target.player.getHealth();
            target.player.setNoDamageTicks(0);
            for (int i = 0; i < 5; i++) wave.update();
            check(target.player.getHealth() == health, "lingering crests cannot repeatedly damage");
            check(
                    target.player.hasPotionEffect(PotionEffectType.SLOWNESS),
                    "ice strip slows enemies");
            check(
                    struck.contains(target.player.getUniqueId()),
                    "wave records a single hit per target");
            for (int i = 0; i < 100; i++) wave.update();
            check(stormDisplays() == 0, "wave expires without displays left behind");
            wave.close();
            target.player.setHealth(100);
            target.player.setNoDamageTicks(0);
            var reserved = new HashSet<UUID>();
            reserved.add(target.player.getUniqueId());
            var direct = new StormWave(module, owner.player, arena, new Vector(0, 0, 1), reserved);
            for (int i = 0; i < 30; i++) direct.update();
            check(
                    target.player.getHealth() == 100,
                    "burst victim cannot take additional wave damage");
            direct.close();
            for (int x = -2; x <= 2; x++)
                for (int y = 0; y <= 2; y++) {
                    var block = arena.clone().add(x, y, 2).getBlock();
                    blocks.put(block, block.getBlockData());
                    block.setType(Material.STONE);
                }
            var blocked =
                    new StormWave(
                            module, owner.player, arena, new Vector(0, 0, 1), new HashSet<>());
            for (int i = 0; i < 40; i++) blocked.update();
            check(target.player.getHealth() == 100, "wave cannot cross a wall");
            blocked.close();
            var gap =
                    new StormWave(
                            module,
                            owner.player,
                            arena.clone().add(0, 30, 0),
                            new Vector(0, 0, 1),
                            new HashSet<>());
            check(
                    !gap.update() && stormDisplays() == 0,
                    "no airborne ground wave without a surface");
            for (var entry : blocks.entrySet()) entry.getKey().setBlockData(entry.getValue());
            blocks.clear();
            // Early release follows the same native crouch state used for activation.
            ((Cooldowner) field(module, "throwCooldown"))
                    .clear(owner.player, owner.player.getInventory().getItemInMainHand());
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
            owner.player.setSneaking(true);
            owner.sneakInput(true);
            fire();
            check(stormDisplays() == 6, "native crouching F creates storm windup");
            owner.player.setSneaking(false);
            owner.sneakInput(false);
            Method update = SeasonWeapons.class.getDeclaredMethod("update");
            update.setAccessible(true);
            update.invoke(module);
            check(
                    module.flights.size() == 1
                            && !(Boolean) field(module.flights.getFirst(), "charged"),
                    "releasing crouch early launches ordinary spear");
            check(stormDisplays() == 0, "early release removes charge visuals");
            check(
                    owner.player
                                    .getAttribute(Attribute.MOVEMENT_SPEED)
                                    .getModifier(StormCharge.SLOW)
                            == null,
                    "early release removes charging slowdown");
            for (var flight : module.flights) flight.close();
            module.flights.clear();
            var cd = (Cooldowner) field(module, "throwCooldown");
            for (boolean charged : new boolean[] {false, true}) {
                owner.player.setSneaking(charged);
                owner.sneakInput(charged);
                cd.clear(owner.player, owner.player.getInventory().getItemInMainHand());
                String path = charged ? "charged.enabled" : "homing.enabled";
                module.spear.config().set(path, false);
                fire();
                check(
                        module.flights.isEmpty()
                                && ((Map<?, ?>) field(module, "charges")).isEmpty(),
                        "disabled throw cannot create a flight or charge: " + path);
                check(
                        cd.remaining(owner.player, owner.player.getInventory().getItemInMainHand())
                                == 0,
                        "disabled throw does not spend cooldown: " + path);
                module.spear.config().set(path, true);
            }
            owner.player.setSneaking(false);
            owner.sneakInput(false);
            module.spear.config().set("storm.charge-rings", 1);
            module.spear.config().set("storm.charge-shards", 0);
            var configuredCharge = new StormCharge(owner.player, module.spear, 20);
            configuredCharge.update();
            check(stormDisplays() == 1, "charge model counts follow configuration");
            configuredCharge.close();
            module.spear.config().set("storm.charge-rings", 2);
            module.spear.config().set("storm.charge-shards", 4);
            owner.player.getInventory().setItemInMainHand(module.blade.getItem());
            long oldTime = world.getFullTime();
            world.setTime(14000);
            module.blade.config().set("passive.enabled", false);
            Method passive = SeasonWeapons.class.getDeclaredMethod("passive", Player.class);
            passive.setAccessible(true);
            passive.invoke(module, owner.player);
            check(
                    owner.player
                                    .getAttribute(Attribute.MOVEMENT_SPEED)
                                    .getModifier(SeasonWeapons.MOVEMENT)
                            == null,
                    "disabled darkness passive cannot grant movement speed");
            module.blade.config().set("passive.enabled", true);
            world.setFullTime(oldTime);
            for (boolean night : new boolean[] {false, true}) {
                ((Map<?, ?>) field(module, "interactions")).clear();
                owner.player.setSneaking(night);
                String path = night ? "night.enabled" : "blindness.enabled";
                var cooldown =
                        (Cooldowner) field(module, night ? "nightCooldown" : "blindCooldown");
                cooldown.clear(owner.player, owner.player.getInventory().getItemInMainHand());
                module.blade.config().set(path, false);
                click(owner.player);
                check(
                        cooldown.remaining(
                                        owner.player,
                                        owner.player.getInventory().getItemInMainHand())
                                == 0,
                        "disabled Night Blade ability does not spend cooldown: " + path);
                check(!module.night.active(), "disabled night cannot change world time");
                module.blade.config().set(path, true);
            }
            owner.player.setSneaking(false);
            owner.player.getInventory().setItemInMainHand(module.spear.getItem());
        } finally {
            for (var entry : blocks.entrySet()) entry.getKey().setBlockData(entry.getValue());
            owner.player.teleport(oldOwner);
            target.player.teleport(oldTarget);
            target.player.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    long stormDisplays() {
        return world.getEntitiesByClass(ItemDisplay.class).stream()
                .filter(e -> e.getPersistentDataContainer().has(StormModels.MARKER))
                .count();
    }

    void freezeClockCases() {
        var clock = new java.util.concurrent.atomic.AtomicLong(1000);
        var locks = new StunLocks(harness, clock::get);
        try {
            locks.freeze(owner.player, 2000);
            Location at = owner.player.getLocation();
            clock.set(2999);
            var held = new PlayerMoveEvent(owner.player, at, at.clone().add(0, 1, 0));
            locks.onMove(held);
            check(
                    held.getTo().distanceSquared(at) < .001,
                    "freeze follows injected server clock rather than wall time");
            clock.set(3000);
            var released = new PlayerMoveEvent(owner.player, at, at.clone().add(0, 1, 0));
            locks.onMove(released);
            check(
                    released.getTo().distanceSquared(at) > .9,
                    "freeze ends exactly at tick deadline");
        } finally {
            locks.disable();
        }
        var ticks = new java.util.concurrent.atomic.AtomicInteger(10);
        var ice = SeasonVisuals.fullFreeze(target.player, 20, ticks::get);
        ticks.set(29);
        check(ice.update(), "ice lasts until common tick deadline");
        ticks.set(30);
        check(!ice.update(), "ice closes at common tick deadline");
    }

    void returnCases() throws Exception {
        var inventory = owner.player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        int slot = inventory.getHeldItemSlot();
        ItemStack original = inventory.getItemInMainHand().clone();
        var lease = module.returning.take(owner.player);
        check(inventory.getItemInMainHand().getType().isAir(), "return lease removes original");
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Material.STONE, 64));
        lease.finish();
        check(module.returning.pending(owner.player), "full inventory retains saved spear");
        inventory.setItem(12, null);
        lease.finish();
        check(
                inventory.getItem(12).equals(original),
                "return preserves exact item and uses free slot");
        lease.finish();
        check(
                java.util.Arrays.stream(inventory.getStorageContents())
                                .filter(item -> module.spear.isItem(item))
                                .count()
                        == 1,
                "repeated completion cannot duplicate spear");
        inventory.setStorageContents(contents);
        inventory.setHeldItemSlot(slot);
        lease = module.returning.take(owner.player);
        inventory.setHeldItemSlot((slot + 1) % 9);
        lease.finish();
        check(inventory.getItem(slot).equals(original), "slot change returns to original slot");
        inventory.setHeldItemSlot(slot);
        module.returning.take(owner.player);
        new GungnirItems().restore(owner.player);
        check(
                inventory.getItem(slot).equals(original),
                "recovery after module restart preserves original");
        // Remove the old in-memory lease after recovery; there is no remaining record to deliver.
        module.returning.close();
        lease = module.returning.take(owner.player);
        var death =
                new org.bukkit.event.entity.PlayerDeathEvent(
                        owner.player,
                        org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.GENERIC)
                                .build(),
                        new ArrayList<>(),
                        0,
                        net.kyori.adventure.text.Component.empty(),
                        false);
        death.setKeepInventory(false);
        module.returning.death(death);
        lease.finish();
        check(
                death.getDrops().size() == 1 && death.getDrops().getFirst().equals(original),
                "death drops in-flight spear exactly once");
        check(
                !module.returning.pending(owner.player) && inventory.getItem(slot) == null,
                "death cannot also return a second spear");
        inventory.setItem(slot, original);
        lease = module.returning.take(owner.player);
        death.setKeepInventory(true);
        module.returning.death(death);
        module.returning.restore(owner.player);
        lease.finish();
        check(inventory.getItem(slot).equals(original), "keepInventory death recovers spear");
        lease = module.returning.take(owner.player);
        var flight = new GungnirFlight(module, owner.player, false, lease);
        try {
            owner.player.setGameMode(GameMode.SPECTATOR);
            check(!flight.update(), "spectator transition stops active damaging flight");
            check(
                    inventory.getItem(slot).equals(original)
                            && !module.returning.pending(owner.player),
                    "spectator transition returns original spear exactly once");
        } finally {
            flight.close();
            owner.player.setGameMode(GameMode.SURVIVAL);
        }
    }

    static final class NativePlayer {
        final Object handle, level, playerList;
        final Object channel;
        final Player player;

        NativePlayer(World world, String name, double x, double y, double z) throws Exception {
            Object server =
                    Bukkit.getServer().getClass().getMethod("getServer").invoke(Bukkit.getServer());
            level = world.getClass().getMethod("getHandle").invoke(world);
            Object profile =
                    type("com.mojang.authlib.GameProfile")
                            .getConstructor(UUID.class, String.class)
                            .newInstance(UUID.randomUUID(), name);
            Object info =
                    type("net.minecraft.server.level.ClientInformation")
                            .getMethod("createDefault")
                            .invoke(null);
            Class<?> sp = type("net.minecraft.server.level.ServerPlayer");
            handle =
                    sp.getConstructor(
                                    type("net.minecraft.server.MinecraftServer"),
                                    type("net.minecraft.server.level.ServerLevel"),
                                    profile.getClass(),
                                    info.getClass())
                            .newInstance(server, level, profile, info);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object flow =
                    Enum.valueOf(
                            (Class) type("net.minecraft.network.protocol.PacketFlow"),
                            "SERVERBOUND");
            Object connection =
                    type("net.minecraft.network.Connection")
                            .getConstructor(flow.getClass())
                            .newInstance(flow);
            channel =
                    type("io.netty.channel.embedded.EmbeddedChannel")
                            .getConstructor()
                            .newInstance();
            field(connection.getClass(), "channel").set(connection, channel);
            field(connection.getClass(), "address")
                    .set(connection, new java.net.InetSocketAddress("127.0.0.1", 25643));
            Object cookie =
                    type("net.minecraft.server.network.CommonListenerCookie")
                            .getMethod("createInitial", profile.getClass(), boolean.class)
                            .invoke(null, profile, false);
            Object listener =
                    type("net.minecraft.server.network.ServerGamePacketListenerImpl")
                            .getConstructor(
                                    type("net.minecraft.server.MinecraftServer"),
                                    connection.getClass(),
                                    sp,
                                    cookie.getClass())
                            .newInstance(server, connection, handle, cookie);
            sp.getField("connection").set(handle, listener);
            Method loaded = listener.getClass().getDeclaredMethod("markClientLoaded");
            loaded.setAccessible(true);
            loaded.invoke(listener);
            try {
                sp.getField("invulnerableTime").setInt(handle, 0);
            } catch (NoSuchFieldException ignored) {
                // The old spawn-immunity counter was removed in 26.3.
            }
            sp.getMethod("setPos", double.class, double.class, double.class)
                    .invoke(handle, x, y, z);
            player = (Player) sp.getMethod("getBukkitEntity").invoke(handle);
            playerList = server.getClass().getMethod("getPlayerList").invoke(server);
            @SuppressWarnings("unchecked")
            List<Object> list =
                    (List<Object>) playerList.getClass().getMethod("getPlayers").invoke(playerList);
            list.add(handle);
            for (Class<?> c = playerList.getClass(); c != null; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields())
                    if (f.getName().equals("playersByUUID")) {
                        f.setAccessible(true);
                        @SuppressWarnings("unchecked")
                        Map<UUID, Object> map = (Map<UUID, Object>) f.get(playerList);
                        map.put(player.getUniqueId(), handle);
                    }
            level.getClass().getMethod("addNewPlayer", sp).invoke(level, handle);
            player.setGameMode(GameMode.SURVIVAL);
            player.setInvulnerable(false);
            player.setGravity(false);
            players.add(this);
        }

        void moveTo(Location to) throws Exception {
            Object connection = handle.getClass().getField("connection").get(handle);
            if (field(connection, "awaitingPositionFromClient") != null) {
                Class<?> ackType =
                        type(
                                "net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket");
                Object ack =
                        ackType.getConstructor(int.class)
                                .newInstance(field(connection, "awaitingTeleport"));
                connection
                        .getClass()
                        .getMethod("handleAcceptTeleportPacket", ackType)
                        .invoke(connection, ack);
            }
            Class<?> packetType =
                    type("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket$Pos");
            Object packet =
                    packetType
                            .getConstructor(
                                    double.class,
                                    double.class,
                                    double.class,
                                    boolean.class,
                                    boolean.class)
                            .newInstance(to.getX(), to.getY(), to.getZ(), false, false);
            connection
                    .getClass()
                    .getMethod(
                            "handleMovePlayer",
                            type("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket"))
                    .invoke(connection, packet);
        }

        void sneakInput(boolean sneak) throws Exception {
            Class<?> inputType = type("net.minecraft.world.entity.player.Input");
            Object input =
                    inputType
                            .getConstructor(
                                    boolean.class,
                                    boolean.class,
                                    boolean.class,
                                    boolean.class,
                                    boolean.class,
                                    boolean.class,
                                    boolean.class)
                            .newInstance(false, false, false, false, false, sneak, false);
            Class<?> packetType =
                    type("net.minecraft.network.protocol.game.ServerboundPlayerInputPacket");
            Object packet = packetType.getConstructor(inputType).newInstance(input);
            Object connection = handle.getClass().getField("connection").get(handle);
            connection
                    .getClass()
                    .getMethod("handlePlayerInput", packetType)
                    .invoke(connection, packet);
        }

        void swapHands() throws Exception {
            Class<?> actionType =
                    type(
                            "net.minecraft.network.protocol.game.ServerboundPlayerActionPacket$Action");
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object action = Enum.valueOf((Class) actionType, "SWAP_ITEM_WITH_OFFHAND");
            Class<?> positionType = type("net.minecraft.core.BlockPos");
            Class<?> directionType = type("net.minecraft.core.Direction");
            Object position = positionType.getField("ZERO").get(null);
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object direction = Enum.valueOf((Class) directionType, "DOWN");
            Class<?> packetType =
                    type("net.minecraft.network.protocol.game.ServerboundPlayerActionPacket");
            Object packet =
                    packetType
                            .getConstructor(actionType, positionType, directionType, int.class)
                            .newInstance(action, position, direction, 0);
            Object connection = handle.getClass().getField("connection").get(handle);
            check(
                    !(Boolean) handle.getClass().getMethod("isImmobile").invoke(handle),
                    "native player connection is active");
            check(
                    (Boolean) connection.getClass().getMethod("hasClientLoaded").invoke(connection),
                    "native player client finished loading");
            connection
                    .getClass()
                    .getMethod("handlePlayerAction", packetType)
                    .invoke(connection, packet);
        }

        void close() throws Exception {
            @SuppressWarnings("unchecked")
            List<Object> list =
                    (List<Object>) playerList.getClass().getMethod("getPlayers").invoke(playerList);
            list.remove(handle);
            for (Class<?> c = playerList.getClass(); c != null; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields())
                    if (f.getName().equals("playersByUUID")) {
                        f.setAccessible(true);
                        ((Map<?, ?>) f.get(playerList)).remove(player.getUniqueId());
                    }
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object reason =
                    Enum.valueOf(
                            (Class) type("net.minecraft.world.entity.Entity$RemovalReason"),
                            "DISCARDED");
            level.getClass()
                    .getMethod("removePlayerImmediately", handle.getClass(), reason.getClass())
                    .invoke(level, handle, reason);
            channel.getClass().getMethod("runPendingTasks").invoke(channel);
            // The embedded transport has no socket or event-loop thread to stop.
            channel.getClass().getMethod("releaseOutbound").invoke(channel);
            channel.getClass().getMethod("releaseInbound").invoke(channel);
        }
    }
}
