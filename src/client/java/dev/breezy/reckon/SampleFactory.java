package dev.breezy.reckon;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Turns a client-visible player into a MovementSample. All knowledge here is what the client already has:
 * synced positions, effects, equipment, and its own copy of the world.
 */
public final class SampleFactory {
	private static final double TELEPORT_DISTANCE = 4.0;

	private SampleFactory() {
	}

	public static MovementSample sample(Player player, ClientLevel level, long tick) {
		double x = player.getX();
		double y = player.getY();
		double z = player.getZ();
		AABB box = player.getBoundingBox();

		boolean loaded = chunksLoaded(level, box);
		boolean supported = loaded && collides(level, player, supportBox(player));
		boolean hidden = !player.isAlive() || player.isRemoved() || player.isSleeping();
		boolean special = player.isSpectator() || player.isCreative() || player.isPassenger()
				|| player.getAbilities().flying || player.isFallFlying() || player.isAutoSpinAttack();
		boolean inFluidOrClimbable = player.isInWater() || player.isInLava() || player.isInPowderSnow
				|| player.onClimbable() || hasCobweb(level, player) || isInBlock(level, player, Blocks.SCAFFOLDING);
		boolean baseExempt = hidden || special || inFluidOrClimbable || !loaded;

		boolean levitation = player.hasEffect(MobEffects.LEVITATION);
		boolean slowFalling = player.hasEffect(MobEffects.SLOW_FALLING);
		boolean swimming = player.isSwimming() || player.isVisuallySwimming();

		boolean speedExempt = baseExempt || levitation || swimming || onFastBlock(level, x, y, z);
		double speedLimit = MovementEngine.SPEED_BASE_BPS * (1.0 + 0.2 * speedAmplifier(player));
		boolean speedEligible = !speedExempt;

		// shortcut: a stalled server looks like hovering; telling them apart needs packet-level update tracking
		boolean hoverEligible = !baseExempt && !levitation && !slowFalling && !supported;

		boolean waterExempt = hidden || special || player.isInLava() || player.isInPowderSnow
				|| player.onClimbable() || hasCobweb(level, player) || !loaded || swimming
				|| player.hasEffect(MobEffects.DOLPHINS_GRACE) || hasFrostWalker(player);
		boolean waterWalkEligible = !waterExempt && !supported && isOnWaterSurface(level, x, y, z);

		boolean clipExempt = hidden || special || player.isInPowderSnow || !loaded
				|| isInBlock(level, player, Blocks.SCAFFOLDING);
		boolean clipEligible = !clipExempt && collides(level, player, box.deflate(0.08, 0.12, 0.08));

		return new MovementSample(tick, x, y, z, speedEligible, speedLimit, hoverEligible, waterWalkEligible, clipEligible);
	}

	public static boolean isHoldingSpear(Player player) {
		return isSpear(player.getMainHandItem()) || isSpear(player.getOffhandItem());
	}

	public static boolean isSpearDamageType(String path) {
		return path.contains("spear");
	}

	public static boolean movedTooFar(double dx, double dy, double dz) {
		return dx * dx + dy * dy + dz * dz > TELEPORT_DISTANCE * TELEPORT_DISTANCE;
	}

	private static double speedAmplifier(Player player) {
		MobEffectInstance effect = player.getEffect(MobEffects.SPEED);
		return effect == null ? 0.0 : Math.max(0, effect.getAmplifier());
	}

	private static boolean collides(ClientLevel level, Player player, AABB box) {
		for (VoxelShape shape : level.getBlockCollisions(player, box)) {
			if (!shape.isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static AABB supportBox(Player player) {
		AABB box = player.getBoundingBox();
		double inset = Math.min(0.05, box.getXsize() * 0.25);
		return new AABB(
				box.minX + inset, box.minY - 0.08, box.minZ + inset,
				box.maxX - inset, box.minY - 0.001, box.maxZ - inset);
	}

	private static boolean chunksLoaded(ClientLevel level, AABB box) {
		double[] xs = {box.minX, (box.minX + box.maxX) * 0.5, box.maxX};
		double[] zs = {box.minZ, (box.minZ + box.maxZ) * 0.5, box.maxZ};
		double[] ys = {box.minY, box.maxY};
		for (double x : xs) {
			for (double z : zs) {
				for (double y : ys) {
					if (!level.isLoaded(BlockPos.containing(x, y, z))) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static boolean onFastBlock(ClientLevel level, double x, double y, double z) {
		BlockState below = level.getBlockState(BlockPos.containing(x, y - 0.2, z));
		return below.is(Blocks.ICE) || below.is(Blocks.PACKED_ICE) || below.is(Blocks.BLUE_ICE)
				|| below.is(Blocks.FROSTED_ICE) || below.is(Blocks.SLIME_BLOCK) || below.is(Blocks.HONEY_BLOCK)
				|| below.is(Blocks.SOUL_SAND) || below.is(Blocks.SOUL_SOIL);
	}

	private static boolean hasCobweb(ClientLevel level, Player player) {
		BlockState feet = level.getBlockState(BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ()));
		BlockState body = level.getBlockState(BlockPos.containing(player.getX(), player.getY() + 1.2, player.getZ()));
		return isSlowBlock(feet) || isSlowBlock(body);
	}

	private static boolean isSlowBlock(BlockState state) {
		return state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH);
	}

	private static boolean isInBlock(ClientLevel level, Player player, Block block) {
		return level.getBlockState(BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ())).is(block)
				|| level.getBlockState(BlockPos.containing(player.getX(), player.getY() + 1.2, player.getZ())).is(block);
	}

	private static boolean isOnWaterSurface(ClientLevel level, double x, double y, double z) {
		BlockPos under = BlockPos.containing(x, y - 0.2, z);
		BlockState underState = level.getBlockState(under);
		if (!underState.is(Blocks.WATER)) {
			return false;
		}
		FluidState fluid = level.getFluidState(under);
		if (!fluid.is(FluidTags.WATER)) {
			return false;
		}
		double surfaceY = under.getY() + fluid.getHeight(level, under);
		double feetAboveSurface = y - surfaceY;
		return feetAboveSurface >= -0.05 && feetAboveSurface <= 0.3;
	}

	private static boolean hasFrostWalker(Player player) {
		ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
		if (boots.isEmpty()) {
			return false;
		}
		for (Holder<Enchantment> enchantment : boots.getEnchantments().keySet()) {
			if (enchantment.unwrapKey().map(key -> key.equals(Enchantments.FROST_WALKER)).orElse(false)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isSpear(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.getItem().builtInRegistryHolder().unwrapKey()
				.map(key -> key.identifier().getPath().toLowerCase(Locale.ROOT).contains("spear"))
				.orElse(false);
	}
}
