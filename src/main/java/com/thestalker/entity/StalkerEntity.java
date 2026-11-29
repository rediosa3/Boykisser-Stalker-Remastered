package com.thestalker.entity;

import com.thestalker.StalkerConfig;
import com.thestalker.init.ModSounds;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A harmless prank entity. It peeks from far away and vanishes when you look at it.
 * Rarely it flies at you (rush) or walks up and says hi (greet).
 */
public class StalkerEntity extends PathfinderMob {
    public static final Set<UUID> ALIVE_UUIDS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    public static final int STALK_LIFETIME_TICKS = 1560; // about 78 seconds

    private static final EntityDataAccessor<Byte> IMAGE_INDEX =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.BYTE);

    private static final EntityDataAccessor<Boolean> SLEEPING =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.BOOLEAN);

    // despawn if a player gets this close while it is just peeking
    private static final float TOO_CLOSE = 8.0F;

    // rush mode
    private static final double RUSH_SPEED = 0.30;       // blocks per tick = 6 blocks/s (sprinting is about 5.6)
    private static final int RUSH_MAX_TICKS = 20 * 40;   // gives up after 40 s
    private static final int LOOP_TICKS = 355;           // clip is about 17.9 s, replay just before it ends
    private static final float CATCH_DISTANCE = 1.5F;

    // greet mode
    private static final double GREET_SPEED = 0.215;     // blocks per tick = about 4.3 blocks/s, a normal walk
    private static final float GREET_DISTANCE = 3.0F;    // says hi from this far
    private static final int GREET_VANISH_TICKS = 20;    // vanishes 1 second after the hi
    private static final int GREET_MAX_TICKS = 20 * 60;  // gives up after 60 s

    private int timer = 0;

    @Nullable private ServerPlayer rushTarget = null;
    private int rushTicks = 0;

    @Nullable private ServerPlayer greetTarget = null;
    private boolean greeted = false;
    private int greetTicks = 0;
    private int greetWaitTicks = 0;

    @Nullable private ServerPlayer sleepTarget = null;

    public StalkerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setNoAi(true);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 1.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(IMAGE_INDEX, (byte) 1);
        this.entityData.define(SLEEPING, false);
    }

    public int getImageIndex() {
        return this.entityData.get(IMAGE_INDEX);
    }

    public void setupStalk(int imageIndex) {
        this.entityData.set(IMAGE_INDEX, (byte) imageIndex);
    }

    // ------------------------------------------------------------------ ticking

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        if (this.rushTarget != null) {
            this.tickRush();
        } else if (this.greetTarget != null) {
            this.tickGreet();
        } else if (this.sleepTarget != null) {
            this.tickSleep();
        } else if (this.isSleepCat()) {
            this.discard();
        } else {
            this.tickStalk();
        }
    }

    public boolean isSleepCat() {
        return this.entityData.get(SLEEPING);
    }

    public void startSleep(ServerPlayer sp) {
        this.sleepTarget = sp;
        this.entityData.set(SLEEPING, true);
        this.setNoGravity(true);
        this.noPhysics = true;
        Vec3 pos = sp.position();
        Direction head = sp.getBedOrientation();
        if (head != null) {
            pos = pos.add(-head.getStepX() * 0.9, 0.0, -head.getStepZ() * 0.9);
        }
        this.moveTo(pos.x, pos.y, pos.z, sp.getYRot(), 0.0F);
    }

    private void tickSleep() {
        ServerPlayer sp = this.sleepTarget;
        if (sp == null || !sp.isAlive() || sp.hasDisconnected() || sp.level() != this.level()) {
            this.discard();
            return;
        }
        if (!sp.isSleeping()) {
            playToPlayer(sp, ModSounds.MEOW.get());
            this.discard();
        }
    }

    private static void playToPlayer(ServerPlayer player, SoundEvent sound) {
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
        player.connection.send(new ClientboundSoundEntityPacket(holder, SoundSource.AMBIENT,
                player, 1.0F, 1.0F, player.level().getRandom().nextLong()));
    }

    private void tickStalk() {
        this.timer++;
        if (this.timer >= STALK_LIFETIME_TICKS) {
            this.discard();
            return;
        }
        if (this.timer < 40) {
            return; // 2 second grace so it does not vanish the instant it spawns
        }
        double angle = StalkerConfig.LOOK_ANGLE_DEGREES.get();
        for (Player p : this.level().players()) {
            if (!(p instanceof ServerPlayer sp)) {
                continue;
            }
            float d = this.distanceTo(sp);
            if (d < TOO_CLOSE) {
                this.discard();
                return;
            }
            if (d <= 160.0F && this.isLookedAtBy(sp, angle)) {
                this.onSpotted(sp);
                return;
            }
        }
    }

    /** True if the player looks within maxAngleDeg of the stalker AND has a clear line to it. */
    private boolean isLookedAtBy(ServerPlayer player, double maxAngleDeg) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        for (double h : new double[]{1.0, 2.0, 3.5}) { // legs/body, middle, head
            Vec3 point = this.position().add(0.0, h, 0.0);
            Vec3 to = point.subtract(eye).normalize();
            double angle = Math.toDegrees(Math.acos(Mth.clamp(look.dot(to), -1.0, 1.0)));
            if (angle >= maxAngleDeg) {
                continue;
            }
            BlockHitResult hit = this.level().clip(new ClipContext(eye, point,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    private void onSpotted(ServerPlayer sp) {
        double rush = StalkerConfig.RUSH_CHANCE_PERCENT.get() / 100.0;
        double greet = StalkerConfig.GREET_CHANCE_PERCENT.get() / 100.0;
        double r = this.random.nextDouble();
        if (r < rush) {
            this.startRush(sp);
            return;
        }
        if (r < rush + greet) {
            this.startGreet(sp);
            return;
        }
        double meowShare = StalkerConfig.MEOW_SHARE_PERCENT.get() / 100.0;
        SoundEvent s;
        if (this.random.nextDouble() < meowShare) {
            s = ModSounds.MEOW.get();
        } else {
            s = this.random.nextBoolean() ? ModSounds.NERD.get() : ModSounds.TAUNT.get();
        }
        playToPlayer(sp, s);
        this.discard();
    }

    // ------------------------------------------------------------------ rush

    public void startRush(ServerPlayer sp) {
        this.rushTarget = sp;
        this.rushTicks = 0;
        this.setNoGravity(true);
        this.noPhysics = true; // flies straight through blocks, breaks nothing
        playToPlayer(sp, ModSounds.CHASE_LOOP.get());
    }

    private void tickRush() {
        if (this.rushTarget == null || !this.rushTarget.isAlive() || this.rushTarget.level() != this.level()) {
            this.discard(); // onRemovedFromWorld stops the loop
            return;
        }
        this.rushTicks++;
        if (this.rushTicks >= RUSH_MAX_TICKS) {
            this.discard();
            return;
        }
        if (this.rushTicks % LOOP_TICKS == 0) {
            playToPlayer(this.rushTarget, ModSounds.CHASE_LOOP.get());
        }

        // caught: stop the loop, meow, vanish
        if (this.distanceTo(this.rushTarget) < CATCH_DISTANCE) {
            this.stopLoop();
            playToPlayer(this.rushTarget, ModSounds.MEOW.get());
            this.discard();
            return;
        }

        // straight line toward the player at constant speed
        Vec3 toPlayer = this.rushTarget.position().subtract(this.position());
        double dist = toPlayer.length();
        this.setPos(this.position().add(toPlayer.normalize().scale(Math.min(RUSH_SPEED, dist))));
    }

    private void stopLoop() {
        if (this.rushTarget != null && this.rushTarget.connection != null) {
            this.rushTarget.connection.send(new ClientboundStopSoundPacket(
                    ModSounds.CHASE_LOOP.get().getLocation(), SoundSource.AMBIENT));
        }
    }

    // ------------------------------------------------------------------ greet

    public void startGreet(ServerPlayer sp) {
        this.greetTarget = sp;
        this.greeted = false;
        this.greetTicks = 0;
        this.greetWaitTicks = 0;
        this.setNoGravity(true); // we place it on the ground ourselves every tick
    }

    private void tickGreet() {
        if (this.greetTarget == null || !this.greetTarget.isAlive() || this.greetTarget.level() != this.level()) {
            this.discard();
            return;
        }
        this.greetTicks++;
        if (this.greetTicks >= GREET_MAX_TICKS) {
            this.discard();
            return;
        }

        if (this.greeted) { // already said hi: wait a moment, then vanish
            this.greetWaitTicks++;
            if (this.greetWaitTicks >= GREET_VANISH_TICKS) {
                this.discard();
            }
            return;
        }

        if (this.distanceTo(this.greetTarget) <= GREET_DISTANCE) { // close enough: say hi
            this.greeted = true;
            playToPlayer(this.greetTarget, ModSounds.HI.get());
            return;
        }

        // walk toward the player along the ground
        Vec3 toPlayer = this.greetTarget.position().subtract(this.position());
        Vec3 flat = new Vec3(toPlayer.x, 0.0, toPlayer.z);
        double len = flat.length();
        if (len < 1.0E-4) {
            return;
        }
        Vec3 step = flat.normalize().scale(Math.min(GREET_SPEED, len));
        double nx = this.getX() + step.x;
        double nz = this.getZ() + step.z;
        BlockPos ground = this.findGround(nx, this.getY(), nz);
        this.setPos(nx, ground != null ? ground.getY() : this.getY(), nz);
    }

    @Nullable
    private BlockPos findGround(double x, double y, double z) {
        BlockPos base = BlockPos.containing(x, y, z);
        for (int dy = 0; dy <= 8; dy++) {
            BlockPos pos = base.below(dy);
            if (!this.level().isEmptyBlock(pos.below()) && this.level().isEmptyBlock(pos)
                    && this.level().isEmptyBlock(pos.above())) {
                return pos;
            }
        }
        for (int dy = 1; dy <= 8; dy++) {
            BlockPos pos = base.above(dy);
            if (!this.level().isEmptyBlock(pos.below()) && this.level().isEmptyBlock(pos)
                    && this.level().isEmptyBlock(pos.above())) {
                return pos;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ bookkeeping

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!this.level().isClientSide) {
            ALIVE_UUIDS.add(this.getUUID());
        }
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (!this.level().isClientSide) {
            ALIVE_UUIDS.remove(this.getUUID());
            if (this.rushTarget != null) {
                this.stopLoop(); // always stop the loop, whatever removed the entity
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public void knockback(double strength, double x, double z) {
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("ImageIndex", this.entityData.get(IMAGE_INDEX));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("ImageIndex")) {
            this.entityData.set(IMAGE_INDEX, tag.getByte("ImageIndex"));
        }
    }
}
