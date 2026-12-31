package com.stillhere;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class FriendEntity extends PathfinderMob {
    public enum Mode { FOLLOW, STAY, STARE, WORK }

    public Mode mode = Mode.FOLLOW;
    public BlockPos stareAt;
    private int seenTicks, workTicks;
    private BlockPos log;

    private static final EntityDataAccessor<Integer> STAGE =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.INT);
    /** A watcher is the distant figure that vanishes when looked at. */
    private static final EntityDataAccessor<Boolean> WATCHER =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> WEARS_YOU =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.BOOLEAN);

    public FriendEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
    }

    private static final EntityDataAccessor<Boolean> CLOWN =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RUSHING =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.BOOLEAN);
    /** The player whose name was said. Set only on the clown that answers. */
    private UUID target;
    private int rushTicks;

    private static final EntityDataAccessor<Boolean> HUNTING =
            SynchedEntityData.defineId(FriendEntity.class, EntityDataSerializers.BOOLEAN);
    private UUID prey;
    private BlockPos heard;
    private int huntTicks;
    private boolean smash;

    private UUID original;
    private Vec3 lastSeen;

    /** The other you: moves the opposite way to every step you take. */
    public void mirror(Player player) {
        original = player.getUUID();
        lastSeen = player.position();
    }

    private void tickMirror() {
        Player p = level().getPlayerByUUID(original);
        if (p == null || tickCount > 400 || distanceTo(p) < 8) {
            vanish();
            return;
        }
        Vec3 step = p.position().subtract(lastSeen);
        lastSeen = p.position();
        if (step.lengthSqr() < 1) {
            BlockPos next = BlockPos.containing(getX() - step.x, getY(), getZ() - step.z);
            // Follow the ground one block up or down, and never walk into walls.
            for (int dy : new int[]{0, 1, -1}) {
                BlockPos at = next.above(dy);
                if (level().getBlockState(at).getCollisionShape(level(), at).isEmpty()
                        && !level().getBlockState(at.below()).getCollisionShape(level(), at.below()).isEmpty()) {
                    setPos(getX() - step.x, at.getY(), getZ() - step.z);
                    break;
                }
            }
        }
        face(p.getEyePosition());
        setPose(p.isCrouching() ? Pose.CROUCHING : Pose.STANDING);
        if (p.swinging) swing(InteractionHand.MAIN_HAND);
    }

    public boolean isHunting() { return entityData.get(HUNTING); }

    public void hunt(Player player, boolean breakThings) {
        prey = player.getUUID();
        smash = breakThings;
        heard = player.blockPosition();
        entityData.set(HUNTING, true);
        entityData.set(CLOWN, true);
    }

    public void hear(Player player, BlockPos pos) {
        if (prey != null && prey.equals(player.getUUID())) heard = pos;
    }

    public boolean isClown() { return entityData.get(CLOWN); }
    public boolean isRushing() { return entityData.get(RUSHING); }

    public void lurk(Player player) {
        target = player.getUUID();
        entityData.set(CLOWN, true);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STAGE, 1);
        entityData.define(CLOWN, false);
        entityData.define(RUSHING, false);
        entityData.define(HUNTING, false);
        entityData.define(WATCHER, false);
        entityData.define(WEARS_YOU, false);
    }

    public int stage() { return entityData.get(STAGE); }
    public void setStage(int v) { entityData.set(STAGE, v); }
    public boolean isWatcher() { return entityData.get(WATCHER); }
    public void setWatcher(boolean v) { entityData.set(WATCHER, v); }
    public boolean wearsYou() { return entityData.get(WEARS_YOU); }
    public void setWearsYou(boolean v) { entityData.set(WEARS_YOU, v); }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.3D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (isHunting()) {
                level().addParticle(ParticleTypes.SMOKE, getRandomX(0.6), getRandomY(), getRandomZ(0.6), 0, 0.01, 0);
            }
            return;
        }
        if (original != null) {
            tickMirror();
            return;
        }
        if (prey != null) {
            tickHunt();
            return;
        }
        if (target != null) {
            tickLurker();
            return;
        }
        if (isWatcher()) {
            tickWatcher();
            return;
        }
        Player player = level().getNearestPlayer(this, -1);
        // Later on he copies you, a moment behind.
        if (tickCount % 30 == 0) {
            boolean copy = stage() >= 4 && player != null && distanceTo(player) < 8 && player.isCrouching();
            setPose(copy ? Pose.CROUCHING : Pose.STANDING);
        }
        if (mode == Mode.WORK) {
            chop(player);
            return;
        }
        if (mode == Mode.FOLLOW && stage() <= 2 && tickCount % 200 == 0
                && player != null && distanceTo(player) < 10) findTree();
        if (mode == Mode.STARE && stareAt != null) {
            getNavigation().stop();
            face(Vec3.atCenterOf(stareAt));
        } else if (mode == Mode.STAY) {
            getNavigation().stop();
        } else if (player != null && !player.isSpectator()) {
            double distance = distanceTo(player);
            if (distance > 24 && player.onGround()) {
                teleportTo(player.getX() + 2, player.getY(), player.getZ() + 2);
                if (!level().noCollision(this)) teleportTo(player.getX(), player.getY(), player.getZ());
            } else if (distance > 5) {
                if (tickCount % 10 == 0) getNavigation().moveTo(player, 1.0D);
            } else {
                getNavigation().stop();
                face(player.getEyePosition());
            }
        }
    }

    /** Only logs with naturally grown leaves on top, so builds are safe. */
    private void findTree() {
        for (BlockPos p : BlockPos.betweenClosed(blockPosition().offset(-8, 0, -8),
                blockPosition().offset(8, 2, 8))) {
            if (!level().getBlockState(p).is(BlockTags.LOGS)) continue;
            BlockPos top = p.immutable();
            for (int i = 0; i < 12 && level().getBlockState(top).is(BlockTags.LOGS); i++) top = top.above();
            BlockState leaves = level().getBlockState(top);
            if (leaves.hasProperty(LeavesBlock.PERSISTENT) && !leaves.getValue(LeavesBlock.PERSISTENT)) {
                log = p.immutable();
                workTicks = 0;
                mode = Mode.WORK;
                setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
                setDropChance(EquipmentSlot.MAINHAND, 0);
                return;
            }
        }
    }

    private void chop(Player player) {
        boolean abort = log == null || ++workTicks > 200 || player == null || distanceTo(player) > 20
                || !level().getBlockState(log).is(BlockTags.LOGS);
        if (!abort) {
            face(Vec3.atCenterOf(log));
            if (distanceToSqr(Vec3.atCenterOf(log)) > 9) {
                if (workTicks % 10 == 1) getNavigation().moveTo(log.getX(), log.getY(), log.getZ(), 1.0D);
                return;
            }
            getNavigation().stop();
            if (workTicks % 8 == 0) swing(InteractionHand.MAIN_HAND, true);
            if (workTicks % 40 != 0) return;
            level().destroyBlock(log, true, this);
        }
        setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        mode = Mode.FOLLOW;
    }

    /** It follows sound. Sprinting and mining give you away; sleeping ends it. */
    private void tickHunt() {
        Player p = level().getPlayerByUUID(prey);
        if (p == null || p.isSleeping() || p.isSpectator() || p.isCreative() || ++huntTicks > 1800) {
            discard();
            return;
        }
        double distance = distanceTo(p);
        if (isRushing()) {
            getNavigation().stop();
            face(p.getEyePosition());
            if (++rushTicks > 12) discard();
            return;
        }
        if (distance < 1.8D && hasLineOfSight(p)) {
            entityData.set(RUSHING, true);
            level().playSound(null, blockPosition(), StillHere.SCREAM.get(), SoundSource.HOSTILE, 1F, 0.8F);
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 140));
            // It hurts, but it never kills.
            p.setHealth(Math.max(1F, p.getHealth() - 8F));
            return;
        }
        boolean noisy = p.isSprinting() || (!p.isCrouching() && distance < 10);
        boolean seen = distance < (p.isCrouching() ? 5 : 14) && hasLineOfSight(p);
        if (noisy || seen) heard = p.blockPosition();
        if (huntTicks % 10 == 0) {
            getNavigation().moveTo(heard.getX() + 0.5, heard.getY(), heard.getZ() + 0.5,
                    noisy || seen ? 1.2D : 0.7D);
            // Quiet for too long: it starts guessing.
            if (blockPosition().closerThan(heard, 2)) {
                heard = heard.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8);
            }
        }
        int beat = distance < 8 ? 12 : distance < 20 ? 24 : 40;
        if (huntTicks % beat == 0) {
            level().playSound(null, p.blockPosition(), StillHere.HEARTBEAT.get(), SoundSource.PLAYERS, 0.8F, 1F);
        }
        if (smash && huntTicks % 20 == 0) {
            for (BlockPos b : BlockPos.betweenClosed(blockPosition().offset(-1, 0, -1),
                    blockPosition().offset(1, 1, 1))) {
                BlockState state = level().getBlockState(b);
                // Only doors, torches and glass panes, and they drop so you can put them back.
                if (state.is(BlockTags.WOODEN_DOORS) || state.is(Blocks.TORCH)
                        || state.is(Blocks.WALL_TORCH) || state.is(Blocks.GLASS_PANE)) {
                    level().destroyBlock(b.immutable(), true, this);
                    break;
                }
            }
        }
    }

    /** Stands behind you. Look back and it comes. Keep facing away and it leaves. */
    private void tickLurker() {
        Player p = level().getPlayerByUUID(target);
        if (p == null || tickCount > 200) {
            discard();
            return;
        }
        face(p.getEyePosition());
        Vec3 away = getEyePosition().subtract(p.getEyePosition()).normalize();
        if (!isRushing()) {
            if (tickCount > 20 && p.getViewVector(1.0F).dot(away) > 0.6D) {
                entityData.set(RUSHING, true);
                level().playSound(null, blockPosition(), StillHere.SCREAM.get(), SoundSource.HOSTILE, 0.9F, 1F);
            } else if (tickCount > 140) {
                discard();
            }
            return;
        }
        Vec3 step = p.position().subtract(position());
        if (step.length() > 1.6D) {
            Vec3 next = position().add(step.normalize().scale(0.55D));
            setPos(next.x, next.y, next.z);
        } else {
            if (rushTicks == 0) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100));
            if (++rushTicks > 12) discard();
        }
    }

    /** Gone in a puff of smoke. */
    private void vanish() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 30, 0.25, 0.7, 0.25, 0.01);
        }
        discard();
    }

    private void tickWatcher() {
        if (tickCount > 900) {
            vanish();
            return;
        }
        for (Player p : level().players()) {
            face(p.getEyePosition());
            Vec3 toMe = getEyePosition().subtract(p.getEyePosition()).normalize();
            boolean lookingAtMe = p.getViewVector(1.0F).dot(toMe) > 0.97D && p.hasLineOfSight(this);
            if (lookingAtMe) seenTicks++;
            if (seenTicks > 12 || distanceTo(p) < 14) {
                vanish();
                return;
            }
        }
    }

    public void face(Vec3 target) {
        double dx = target.x - getX(), dy = target.y - getEyeY(), dz = target.z - getZ();
        float yaw = (float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90F;
        float pitch = (float) -(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180 / Math.PI);
        setYRot(yaw);
        setXRot(pitch);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    public void wave() {
        swing(InteractionHand.MAIN_HAND, true);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isWatcher() || isClown() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) {
            face(sp.getEyePosition());
            Director.onInteract(sp, sp.getMainHandItem());
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)) {
            return super.hurt(source, amount);
        }
        if (!level().isClientSide && source.getEntity() instanceof Player) {
            if (isClown()) return false;
            if (isWatcher()) discard();
            else Director.onFriendHit();
        }
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}
