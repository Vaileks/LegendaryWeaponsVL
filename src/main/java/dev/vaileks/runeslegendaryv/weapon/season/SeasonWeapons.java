package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.RunesLegendaryV;
import dev.vaileks.runeslegendaryv.compat.ServerCompat;
import dev.vaileks.runeslegendaryv.config.Language;
import dev.vaileks.runeslegendaryv.support.Cooldowner;
import dev.vaileks.runeslegendaryv.support.Feedback;
import dev.vaileks.runeslegendaryv.support.TeamAllies;
import dev.vaileks.runeslegendaryv.weapon.ULegendaryContext;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SeasonWeapons implements Listener {
    static final NamespacedKey MOVEMENT =
            new NamespacedKey("legendaryweaponsvl", "night_blade_movement");
    private static SeasonWeapons instance;
    final JavaPlugin plugin;
    final SeasonItem blade;
    final SeasonItem spear;
    final StunLocks locks;
    final SeasonDamage nativeDamage = new SeasonDamage();
    final NightCycle night = new NightCycle();
    final GungnirItems returning = new GungnirItems();
    private final Cooldowner blindCooldown = new Cooldowner("night_blade_blindness");
    private final Cooldowner nightCooldown = new Cooldowner("night_blade_night");
    private final Cooldowner throwCooldown = new Cooldowner("gungnir_throw");
    final List<GungnirFlight> flights = new ArrayList<>();
    final List<SeasonVisuals.Effect> effects = new ArrayList<>();
    final Map<UUID, BlindVeil> blindVeils = new HashMap<>();
    final Map<UUID, NightShadow> shadows = new HashMap<>();
    final Map<UUID, Integer> freezeImmunity = new HashMap<>();
    private final Map<UUID, Integer> frozenUntil = new HashMap<>();
    private final Map<UUID, Integer> resurrected = new HashMap<>();
    private final Map<UUID, Charge> charges = new HashMap<>();
    private final Map<UUID, Integer> throwNotices = new HashMap<>();
    private final Map<UUID, Integer> interactions = new HashMap<>();
    private BukkitTask ticker;
    private boolean veilUnavailable;
    private BlindAttempt pendingBlindness;

    private static final class BlindAttempt {
        final UUID target;
        final PotionEffect effect;
        EntityPotionEffectEvent outcome;

        BlindAttempt(LivingEntity target, PotionEffect effect) {
            this.target = target.getUniqueId();
            this.effect = effect;
        }
    }

    int tick;

    private record Charge(
            Player player, String identity, UUID world, int until, StormCharge visual) {}

    private SeasonWeapons(RunesLegendaryV plugin, ULegendaryContext context) {
        blade = new SeasonItem(context, "NightBlade");
        spear = new SeasonItem(context, "Gungnir");
        this.plugin = plugin;
        this.locks = new StunLocks(plugin, () -> tick * 50L);
    }

    public static SeasonWeapons enable(RunesLegendaryV plugin, ULegendaryContext context) {
        disable();
        SeasonWeapons module = new SeasonWeapons(plugin, context);
        instance = module;
        for (var world : Bukkit.getWorlds()) NightCycle.recover(world);
        Bukkit.getPluginManager().registerEvents(module, plugin);
        Bukkit.getPluginManager().registerEvents(module.locks, plugin);
        Bukkit.getPluginManager().registerEvents(module.nativeDamage, plugin);
        module.locks.registerPaperJump();
        for (Player player : Bukkit.getOnlinePlayers()) {
            var movement =
                    player.getAttribute(
                            dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
            if (movement != null) ServerCompat.removeModifier(movement, StormCharge.SLOW);
        }
        module.returning.retry();
        module.ticker = Bukkit.getScheduler().runTaskTimer(plugin, module::update, 1, 1);
        return module;
    }

    public java.util.List<dev.vaileks.runeslegendaryv.weapon.AbstractLegendaryWeapon> items() {
        return List.of(blade, spear);
    }

    /** Upgrade previous stock veil settings while preserving custom durations and models. */
    public static boolean migrateVeil(org.bukkit.configuration.file.YamlConfiguration config) {
        boolean changed = false;
        if (config.isSet("blindness.duration-ticks")
                && (config.getInt("blindness.duration-ticks") == 80
                        || config.getInt("blindness.duration-ticks") == 120)) {
            config.set("blindness.duration-ticks", 100);
            changed = true;
        }
        if ("bloodlegendary:blind_veil".equals(config.getString("visuals.blind-veil.model"))) {
            config.set("visuals.blind-veil.model", "runeslegendary:night_blackout");
            changed = true;
        }
        for (String path : List.of("passive.movement-speed-bonus",
                "passive.darkness-speed-amplifier", "passive.darkness-threshold",
                "passive.underground-darkness", "blindness.weakness-enabled",
                "blindness.weakness-amplifier", "blindness.darkness-enabled",
                "visuals.activation-sound", "visuals.activation-volume", "visuals.activation-pitch")) {
            if (config.isSet(path)) { config.set(path, null); changed = true; }
        }
        if (config.isSet("attack-damage") && config.getDouble("attack-damage") == 10) {
            config.set("attack-damage", 8); changed = true;
        }
        if (config.isSet("passive.night-damage") && config.getDouble("passive.night-damage") == 14) {
            config.set("passive.night-damage", 8.5); changed = true;
        }
        if (config.isSet("blindness.duration-ticks") && config.getInt("blindness.duration-ticks") == 160) {
            config.set("blindness.duration-ticks", 100); changed = true;
        }
        return changed;
    }

    public static void disable() {
        if (instance == null) return;
        SeasonWeapons m = instance;
        if (m.ticker != null) m.ticker.cancel();
        for (Charge charge : m.charges.values())
            if (charge.visual() != null) charge.visual().close();
        m.charges.clear();
        m.locks.disable();
        for (GungnirFlight flight : m.flights) flight.close();
        m.returning.close();
        for (var effect : m.effects) effect.close();
        for (var veil : m.blindVeils.values()) veil.close();
        m.blindVeils.clear();
        m.night.close();
        for (var shadow : m.shadows.values()) shadow.close();
        m.shadows.clear();
        for (Player player : Bukkit.getOnlinePlayers()) m.removeMovement(player);
        HandlerList.unregisterAll(m);
        HandlerList.unregisterAll(m.locks);
        HandlerList.unregisterAll(m.nativeDamage);
        instance = null;
    }

    private void update() {
        tick++;
        night.tick();
        flights.removeIf(flight -> !flight.update());
        effects.removeIf(effect -> !effect.update());
        blindVeils.values().removeIf(veil -> !veil.update());
        shadows.values().removeIf(shadow -> !shadow.update());
        var ready = new ArrayList<Charge>();
        charges.values()
                .removeIf(
                        charge -> {
                            if (!charge.player().isOnline()
                                    || charge.player().isDead()
                                    || !permitted(charge.player())
                                    || frozen(charge.player())
                                    || !charge.player().getWorld().getUID().equals(charge.world())
                                    || !charge.identity()
                                            .equals(
                                                    identity(
                                                            charge.player()
                                                                    .getInventory()
                                                                    .getItemInMainHand()))) {
                                if (charge.visual() != null) charge.visual().close();
                                return true;
                            }
                            if (tick >= charge.until()
                                    || spear.config().getBoolean("storm.release-early", true)
                                            && spear.config().getBoolean("homing.enabled", true)
                                            && !SeasonWeapons.sneaking(charge.player())) {
                                if (charge.visual() != null) charge.visual().close();
                                ready.add(charge);
                                return true;
                            }
                            if (charge.visual() != null) charge.visual().update();
                            else
                                SeasonVisuals.charge(
                                        charge.player(),
                                        spear.integer("visuals.particle-count", 12, 0, 80));
                            return false;
                        });
        for (Charge charge : ready)
            if (permitted(charge.player())) launch(charge.player(), tick >= charge.until());
        frozenUntil.entrySet().removeIf(e -> e.getValue() <= tick);
        freezeImmunity.entrySet().removeIf(e -> e.getValue() <= tick);
        resurrected.entrySet().removeIf(e -> e.getValue() < tick);
        if (tick % 20 == 0) returning.retry();
        if (tick % 5 == 0) for (Player player : Bukkit.getOnlinePlayers()) passive(player);
    }

    private void passive(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        boolean active =
                blade.isItem(held)
                        && blade.config().getBoolean("passive.enabled", true)
                        && !player.isDead()
                        && player.getGameMode() != GameMode.SPECTATOR
                        && NightCycle.night(player.getWorld())
                        && permitted(player);
        if (blade.isItem(held)) {
            blade.refresh(held, active);
            player.getInventory().setItemInMainHand(held);
        }
        var attribute =
                player.getAttribute(dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
        if (attribute == null) return;
        // Remove the previous transient bonus: movement now belongs to the held item.
        for (var old : List.copyOf(attribute.getModifiers()))
            if (old.getKey().equals(MOVEMENT)) attribute.removeModifier(old);
    }

    private void removeMovement(Player player) {
        var attribute =
                player.getAttribute(dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
        if (attribute != null)
            for (var modifier : List.copyOf(attribute.getModifiers()))
                if (modifier.getKey().equals(MOVEMENT)) attribute.removeModifier(modifier);
    }

    static boolean sneaking(Player player) {
        try {
            var getter = Player.class.getMethod("getCurrentInput");
            Object input = getter.invoke(player);
            return player.isSneaking()
                    || (Boolean) getter.getReturnType().getMethod("isSneak").invoke(input);
        } catch (NoSuchMethodException ignored) {
            return player.isSneaking();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot read player input", error);
        }
    }

    private boolean permitted(Player player) {
        return player.getGameMode() != GameMode.SPECTATOR;
    }

    boolean enemy(Player player, Entity entity) {
        if (!(entity instanceof LivingEntity target)
                || target == player
                || SeasonVisuals.cosmetic(target)
                || target.isDead()
                || !target.isValid()
                || target instanceof org.bukkit.entity.ArmorStand
                || player.getWorld() != target.getWorld()
                || target instanceof Player otherAlly && TeamAllies.areAllies(player, otherAlly))
            return false;
        if (target instanceof Tameable pet
                && player.getUniqueId()
                        .equals(pet.getOwner() == null ? null : pet.getOwner().getUniqueId()))
            return false;
        if (target instanceof Player other
                && (!player.getWorld().getPVP()
                        || !player.canSee(other)
                        || other.getGameMode() == GameMode.CREATIVE
                        || other.getGameMode() == GameMode.SPECTATOR)) return false;
        if (target instanceof Player other) {
            for (var board : List.of(player.getScoreboard(), other.getScoreboard())) {
                var team = board.getEntryTeam(player.getName());
                if (team != null && !team.allowFriendlyFire() && team.hasEntry(other.getName()))
                    return false;
            }
        }
        return true;
    }

    boolean affect(Player player, LivingEntity target, double cost) {
        return enemy(player, target)
                && !dev.vaileks.runeslegendaryv.weapon.Excalibur.protectPureDamage(
                        target, Math.max(0, cost))
                && !dev.vaileks.runeslegendaryv.weapon.perchatkastoikosti.Gauntlet
                        .protectPureDamage(target, Math.max(0, cost))
                && !dev.vaileks.runeslegendaryv.support.DamageBridge.justResurrected(target);
    }

    private static String identity(ItemStack item) {
        return item == null || !item.hasItemMeta()
                ? null
                : item.getItemMeta()
                        .getPersistentDataContainer()
                        .get(
                                dev.vaileks.runeslegendaryv.weapon.AbstractLegendaryWeapon.ID,
                                org.bukkit.persistence.PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void interact(PlayerInteractEvent event) {
        if (frozen(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR
                        && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!blade.isItem(item)) return;
        if (event.useItemInHand() == org.bukkit.event.Event.Result.DENY) return;
        event.setCancelled(true);
        int now = ServerCompat.tick();
        Integer last = interactions.put(player.getUniqueId(), now);
        if (last != null && now - last < 2 || !permitted(player)) return;
        if (player.isSneaking()) {
            if (!blade.config().getBoolean("night.enabled", true)) {
                throwNotice(player, "messages.season-disabled");
                return;
            }
            if (Feedback.hasCooldown(nightCooldown, player, item)) return;
            if (night.active() || night.cooldownMillis() > 0) {
                Feedback.waiting(
                        player, Math.max(night.remainingTicks() * 50L, night.cooldownMillis()));
                return;
            }
            night.start(
                    blade.integer("night.duration-ticks", 2400, 20, 12000),
                    blade.integer("night.start-time", 14000, 13000, 20000),
                    blade.integer("night.server-cooldown-ticks", 12000, 0, 72000));
            start(
                    nightCooldown,
                    player,
                    item,
                    blade.integer("night.cooldown-ticks", 12000, 1, 72000));
            effects.add(SeasonVisuals.bats(plugin, player,
                    blade.integer("visuals.bats.count", 6, 0, 16),
                    blade.integer("visuals.bats.duration-ticks", 30, 1, 80)));
            player.getWorld()
                    .playSound(player.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 1, .6f);
        } else {

            if (!blade.config().getBoolean("blindness.enabled", true)) {
                throwNotice(player, "messages.season-disabled");
                return;
            }
            if (Feedback.hasCooldown(blindCooldown, player, item)) return;
            double radius = blade.number("blindness.radius", 6, 1, 16);
            for (Entity entity :
                    player.getWorld()
                            .getNearbyEntities(player.getLocation(), radius, radius, radius))
                if (entity instanceof LivingEntity target
                        && target.getLocation().distanceSquared(player.getLocation())
                                <= radius * radius
                        && player.hasLineOfSight(target)
                        && affect(player, target, blade.number("blindness.shield-cost", 4, 0, 30)))
                    blind(target);
            start(
                    blindCooldown,
                    player,
                    item,
                    blade.integer("blindness.cooldown-ticks", 600, 1, 72000));
            effects.add(SeasonVisuals.bats(plugin, player,
                    blade.integer("visuals.bats.count", 6, 0, 16),
                    blade.integer("visuals.bats.duration-ticks", 30, 1, 80)));
            shadows.compute(player.getUniqueId(), (id, previous) -> {
                if (previous != null) previous.close();
                return new NightShadow(plugin, player, blade.integer("shadow.duration-ticks", 40, 1, 100), () -> tick);
            });
        }
    }

    private void blind(LivingEntity target) {
        int duration = BlindVeil.duration(blade, target.getWorld());
        var currentBlindness = target.getPotionEffect(PotionEffectType.BLINDNESS);
        if (currentBlindness != null && (currentBlindness.getAmplifier() > 0
                || currentBlindness.isInfinite() || currentBlindness.getDuration() > duration)) return;
        PotionEffect effect =
                new PotionEffect(PotionEffectType.BLINDNESS, duration, 0, true, false, true);
        BlindAttempt attempt = new BlindAttempt(target, effect);
        BlindAttempt previous = pendingBlindness;
        pendingBlindness = attempt;
        try {
            // CraftLivingEntity returns true even if a potion event is cancelled.
            target.addPotionEffect(effect);
        } finally {
            pendingBlindness = previous;
        }
        EntityPotionEffectEvent result = attempt.outcome;
        if (result == null
                || result.isCancelled()
                || result.getAction() == EntityPotionEffectEvent.Action.CHANGED
                        && !result.isOverride()
                || !target.hasPotionEffect(PotionEffectType.BLINDNESS)) return;
        if (!(target instanceof Player player)
                || !blade.config().getBoolean("visuals.blind-veil.enabled", true)
                || veilUnavailable) {
            int transitions = blade.integer("visuals.blind-veil.close-ticks", 12, 0, 40)
                    + blade.integer("visuals.blind-veil.open-ticks", 16, 0, 40);
            target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS,
                    Math.max(1, duration - transitions), 0, true, false, true));
            return;
        }
        BlindVeil veil = blindVeils.get(player.getUniqueId());
        if (veil != null) {
            veil.refresh(duration);
            return;
        }
        try {
            blindVeils.put(player.getUniqueId(), new BlindVeil(plugin, player, blade, duration));
        } catch (RuntimeException error) {
            veilUnavailable = true;
            plugin.getLogger()
                    .log(
                            java.util.logging.Level.WARNING,
                            "Night Blade veil unavailable; blindness and cooldowns remain active",
                            error);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void blindnessOutcome(EntityPotionEffectEvent event) {
        if (pendingBlindness != null
                && pendingBlindness.target.equals(event.getEntity().getUniqueId())
                && pendingBlindness.effect.equals(event.getNewEffect()))
            pendingBlindness.outcome = event;
    }

    private void clearShadow(UUID owner) {
        NightShadow shadow = shadows.remove(owner);
        if (shadow != null) shadow.close();
    }

    private void clearVeil(UUID player) {
        BlindVeil veil = blindVeils.remove(player);
        if (veil != null) veil.close();
    }

    private void start(Cooldowner cooldown, Player player, ItemStack item, int ticks) {
        cooldown.setCooldownWithoutIndicator(player, item, ticks);
        player.getInventory().setItemInMainHand(item);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void swap(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (frozen(player)) {
            event.setCancelled(true);
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!spear.isItem(held)) return;
        boolean blocked = event.isCancelled();
        event.setCancelled(true);
        if (blocked) {
            throwNotice(player, "messages.gungnir-blocked");
            return;
        }
        if (!permitted(player)) {
            throwNotice(player, "messages.gungnir-region");
            return;
        }
        boolean charged = SeasonWeapons.sneaking(player);
        if (!spear.config().getBoolean(charged ? "charged.enabled" : "homing.enabled", true)) {
            throwNotice(player, "messages.season-disabled");
            return;
        }
        if (returning.pending(player)) {
            throwNotice(player, "messages.gungnir-pending");
            return;
        }
        if (Feedback.hasCooldown(throwCooldown, player, held)) return;
        if (charges.containsKey(player.getUniqueId())) {
            throwNotice(player, "messages.gungnir-charging");
            return;
        }
        String identity = spear.ensureIdentity(held);
        player.getInventory().setItemInMainHand(held);
        start(
                throwCooldown,
                player,
                held,
                spear.integer(
                        charged ? "charged.cooldown-ticks" : "homing.cooldown-ticks",
                        charged ? 900 : 500,
                        1,
                        72000));
        if (charged) {
            int duration = spear.integer("charged.charge-ticks", 20, 1, 100);
            StormCharge visual =
                    spear.config().getBoolean("storm.enabled", true)
                            ? new StormCharge(player, spear, duration)
                            : null;
            charges.put(
                    player.getUniqueId(),
                    new Charge(
                            player, identity, player.getWorld().getUID(), tick + duration, visual));
        } else launch(player, false);
    }

    private void launch(Player player, boolean charged) {
        GungnirItems.Lease lease = returning.take(player);
        try {
            flights.add(new GungnirFlight(this, player, charged, lease));
        } catch (RuntimeException error) {
            lease.finish();
            throw error;
        }
    }

    private void throwNotice(Player player, String text) {
        Integer last = throwNotices.get(player.getUniqueId());
        if (last != null && tick - last < 20) return;
        throwNotices.put(player.getUniqueId(), tick);
        ServerCompat.sendMessage(player, Language.component(text));
    }

    boolean hit(Player owner, LivingEntity target, double damage, int duration) {
        if (!affect(owner, target, 0)
                || !nativeDamage.apply(target, owner, damage)
                || target.isDead()) return false;
        if (duration <= 0
                || resurrected.getOrDefault(target.getUniqueId(), -1) >= tick
                || freezeImmunity.getOrDefault(target.getUniqueId(), 0) > tick) return true;
        freezeImmunity.put(
                target.getUniqueId(),
                tick + duration + spear.integer("freeze.immunity-ticks", 100, 0, 400));
        if (target instanceof Player player) {
            frozenUntil.put(player.getUniqueId(), tick + duration);
            locks.freeze(player, duration * 50L);
            effects.add(SeasonVisuals.fullFreeze(player, duration, () -> tick));
        } else
            target.addPotionEffect(
                    new PotionEffect(PotionEffectType.SLOWNESS, duration, 10, true, true, true));
        if (!(target instanceof Player))
            effects.add(
                    SeasonVisuals.freeze(
                            target, duration, spear.integer("visuals.ice-shards", 6, 0, 12)));
        return true;
    }

    private void cancelCharge(Player player) {
        Charge charge = charges.remove(player.getUniqueId());
        if (charge != null && charge.visual() != null) charge.visual().close();
    }

    private boolean frozen(Player player) {
        return frozenUntil.getOrDefault(player.getUniqueId(), 0) > tick;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nightStrike(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.isCancelled()) return;
        if (!(event.getDamager() instanceof Player player)
                || !(event.getEntity() instanceof LivingEntity target)
                || event.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || event.getFinalDamage() <= 0 || target.isDead() || frozen(player)
                || !blade.isItem(player.getInventory().getItemInMainHand())
                || !enemy(player, target)
                || !blade.config().getBoolean("slowness.enabled", true)
                || blade.config().getBoolean("slowness.night-only", true) && !NightCycle.night(player.getWorld())) return;
        double chance = blade.number("slowness.chance", .30, 0, 1);
        if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() < chance)
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    blade.integer("slowness.duration-ticks", 40, 1, 1200),
                    blade.integer("slowness.amplifier", 0, 0, 4), true, false, true));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void cosmeticHit(org.bukkit.event.entity.ProjectileHitEvent event) {
        if (SeasonVisuals.cosmetic(event.getHitEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void cosmeticDamage(org.bukkit.event.entity.EntityDamageEvent event) {
        if (SeasonVisuals.cosmetic(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void frozenAttack(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && frozen(player)) event.setCancelled(true);
    }

    @EventHandler
    public void joined(org.bukkit.event.player.PlayerJoinEvent event) {
        var movement =
                event.getPlayer()
                        .getAttribute(dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
        if (movement != null) ServerCompat.removeModifier(movement, StormCharge.SLOW);
        returning.restore(event.getPlayer());
        NightShadow.joined(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void resurrect(EntityResurrectEvent event) {
        resurrected.put(event.getEntity().getUniqueId(), tick + 2);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        cancelCharge(event.getPlayer());
        frozenUntil.remove(event.getPlayer().getUniqueId());
        interactions.remove(event.getPlayer().getUniqueId());
        throwNotices.remove(event.getPlayer().getUniqueId());
        removeMovement(event.getPlayer());
        clearVeil(event.getPlayer().getUniqueId());
        clearShadow(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void death(PlayerDeathEvent event) {
        cancelCharge(event.getEntity());
        frozenUntil.remove(event.getEntity().getUniqueId());
        returning.death(event);
        removeMovement(event.getEntity());
        clearVeil(event.getEntity().getUniqueId());
        clearShadow(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void world(PlayerChangedWorldEvent event) {
        cancelCharge(event.getPlayer());
        frozenUntil.remove(event.getPlayer().getUniqueId());
        removeMovement(event.getPlayer());
        clearVeil(event.getPlayer().getUniqueId());
        clearShadow(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unloaded(WorldUnloadEvent event) {
        night.unload(event.getWorld());
    }

    @EventHandler
    public void loaded(WorldLoadEvent event) {
        NightCycle.recover(event.getWorld());
        night.addWorld(event.getWorld(), blade.integer("night.start-time", 14000, 13000, 20000));
    }
}
