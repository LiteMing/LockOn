package tfar.lockon;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static net.minecraftforge.common.MinecraftForge.EVENT_BUS;
import static tfar.lockon.LockOn.MODID;

public class LockOnHandler {

    public static KeyMapping LOCK_ON;
    public static KeyMapping TAB;

    public static List<LivingEntity> list = new ArrayList<>();

    private static final Minecraft mc = Minecraft.getInstance();

    // 锁定状态下的鼠标输入处理
    private static boolean isProcessingLockOnInput = false;
    private static double accumulatedMouseX = 0.0;
    private static double accumulatedMouseY = 0.0;

    // 移动速度系数
    private static final float DEFAULT_SPEED_MULTIPLIER = 2.0f;

    public static void client(FMLClientSetupEvent e) {
        EVENT_BUS.addListener(LockOnHandler::logOff);
        EVENT_BUS.addListener(LockOnHandler::tick);
    }

    public static void keyBind(RegisterKeyMappingsEvent e) {
        LOCK_ON = new KeyMapping("key." + MODID + ".lock_on", GLFW.GLFW_KEY_O, "key.categories." + MODID);
        TAB = new KeyMapping("key." + MODID + ".tab", GLFW.GLFW_KEY_TAB, "key.categories." + MODID);
        e.register(LOCK_ON);
        e.register(TAB);
    }

    public static void renderWorldLast(Entity entity, PoseStack poseStack, MultiBufferSource buffers, Quaternionf quaternion) {
        if (targeted == entity && LockOn.ClientConfig.renderIcons.get()) {
            VertexConsumer builder = buffers.getBuffer(ModRenderType.RENDER_TYPE);
            poseStack.pushPose();

            poseStack.translate(0, entity.getBbHeight()/2, 0);
            poseStack.mulPose(quaternion);

            float rotate = (Util.getNanos() /-8_000_000f);
            poseStack.mulPose(Axis.ZP.rotationDegrees(rotate));

            float w = (float)(double)LockOn.ClientConfig.width.get();
            float h = (float)(double)LockOn.ClientConfig.height.get();

            int color = 0xffffff00;

            try {
                color = Integer.decode(LockOn.ClientConfig.color.get());
            } catch (NumberFormatException e) {
                //wut
            }
            RenderSystem.disableCull();
            fillTriangles(builder,poseStack.last().pose(),0,entity.getBbHeight() / 2f, -w/2f, h,entity.getBbHeight() / 2f,0,color);
            poseStack.popPose();
        }
    }

    private static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            while (LOCK_ON.consumeClick()) {
                if (lockedOn) {
                    leaveLockOn();
                } else {
                    attemptEnterLockOn(Minecraft.getInstance().player);
                }
            }

            while (TAB.consumeClick()) {
                if (lockedOn) {
                    tabToNextEnemy(Minecraft.getInstance().player);
                }
            }
            tickLockedOn();
            processLockOnMovement(Minecraft.getInstance().player);
        }
    }

    private static void logOff(ClientPlayerNetworkEvent.LoggingOut e) {
        leaveLockOn();
    }

    public static boolean lockedOn;
    private static Entity targeted;

    public static boolean lockY = true;

    public static boolean handleKeyPress(Player player, double deltaX, double deltaY) {
        if (player != null && !mc.isPaused()) {
            if (lockedOn && targeted != null) {
                // 锁定状态下，将鼠标输入转换为玩家移动
                isProcessingLockOnInput = true;
                accumulatedMouseX += deltaX;
                accumulatedMouseY += deltaY;

                // 继续执行锁定逻辑，使视角跟随目标
                Vec3 targetPos = targeted.position().add(0,targeted.getEyeHeight(),0);
                Vec3 targetVec = targetPos.subtract(player.position().add(0,player.getEyeHeight(),0)).normalize();
                double targetAngleX = Mth.wrapDegrees(Math.atan2(-targetVec.x, targetVec.z) * 180 / Math.PI);
                double targetAngleY = Math.atan2(targetVec.y , targetVec.horizontalDistance()) * 180 / Math.PI;
                double xRot = Mth.wrapDegrees(player.getXRot());
                double yRot = Mth.wrapDegrees(player.getYRot());
                double toTurnX = Mth.wrapDegrees(yRot - targetAngleX);
                double toTurnY = Mth.wrapDegrees(xRot + targetAngleY);

                player.turn(-toTurnX,-toTurnY);
                return true;
            }
        }
        return false;
    }

    private static void processLockOnMovement(Player player) {
        if (!lockedOn || player == null || !isProcessingLockOnInput) return;

        // 检查是否启用了鼠标移动功能
        if (!LockOn.CLIENT.enableMouseMovement.get()) {
            // 重置累积的输入
            accumulatedMouseX = 0.0;
            accumulatedMouseY = 0.0;
            isProcessingLockOnInput = false;
            return;
        }

        // 获取玩家的飞行速度
        float flySpeed = player.getAbilities().getFlyingSpeed();

        // 根据飞行状态选择不同的参数
        boolean isFlying = player.getAbilities().flying;
        double speedMultiplier = isFlying ?
                LockOn.CLIENT.flyingSpeedMultiplier.get() :
                LockOn.CLIENT.groundSpeedMultiplier.get();
        double sensitivity = isFlying ?
                LockOn.CLIENT.flyingSensitivity.get() :
                LockOn.CLIENT.groundSensitivity.get();

        float maxMoveSpeed = (float)(flySpeed * speedMultiplier);

        // 将累积的鼠标输入转换为移动输入
        double moveX = accumulatedMouseX * sensitivity;
        double moveY = accumulatedMouseY * sensitivity;

        // 限制移动速度
        double moveLength = Math.sqrt(moveX * moveX + moveY * moveY);
        if (moveLength > maxMoveSpeed) {
            double scale = maxMoveSpeed / moveLength;
            moveX *= scale;
            moveY *= scale;
        }

        // 应用移动 - 注意这里是**添加**到现有速度，而不是替换
        if (Math.abs(moveX) > 0.01 || Math.abs(moveY) > 0.01) {
            if (isFlying) {
                addFlyingMovement(player, moveX, moveY, maxMoveSpeed, moveLength);
            } else {
                addGroundMovement(player, moveX, moveY, maxMoveSpeed, moveLength);
            }
        }

        // 重置累积的输入
        accumulatedMouseX = 0.0;
        accumulatedMouseY = 0.0;
        isProcessingLockOnInput = false;
    }

    private static void addFlyingMovement(Player player, double moveX, double moveY, float maxMoveSpeed, double moveLength) {
        // 获取玩家当前的移动方向（水平）
        Vec3 forward = player.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = new Vec3(0, 1, 0); // 垂直方向

        // 计算鼠标移动向量：鼠标左右控制水平移动，上下控制垂直移动
        Vec3 horizontalMove = right.scale(moveX);
        Vec3 verticalMove = up.scale(-moveY); // 负号使鼠标向上时玩家向上移动

        Vec3 mouseMove = horizontalMove.add(verticalMove);

        // 使用配置中的移动缩放
        double finalSpeedFactor = Math.min(moveLength, maxMoveSpeed) * LockOn.CLIENT.flyingMovementScale.get();

        // 计算鼠标移动产生的速度增量
        Vec3 mouseMoveVelocity = mouseMove.normalize().scale(finalSpeedFactor);

        // **添加**到现有速度，而不是替换
        Vec3 currentVelocity = player.getDeltaMovement();
        Vec3 newVelocity = currentVelocity.add(mouseMoveVelocity);

        // 可选：限制最大速度以防止过快
        double maxTotalSpeed = maxMoveSpeed * 2.0; // 允许比单独鼠标移动更快
        if (newVelocity.length() > maxTotalSpeed) {
            newVelocity = newVelocity.normalize().scale(maxTotalSpeed);
        }

        player.setDeltaMovement(newVelocity);
    }

    private static void addGroundMovement(Player player, double moveX, double moveY, float maxMoveSpeed, double moveLength) {
        // 获取玩家当前的移动方向（仅水平）
        Vec3 forward = player.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();

        // 计算鼠标移动向量（前后左右移动）
        Vec3 mouseMove = forward.scale(-moveY).add(right.scale(moveX));

        // 使用配置中的移动缩放
        double finalSpeedFactor = Math.min(moveLength, maxMoveSpeed) * LockOn.CLIENT.groundMovementScale.get();

        // 计算鼠标移动产生的水平速度增量
        Vec3 mouseMoveVelocity = mouseMove.normalize().scale(finalSpeedFactor);

        // **添加**到现有速度的水平分量，保持垂直速度不变
        Vec3 currentVelocity = player.getDeltaMovement();
        Vec3 newVelocity = new Vec3(
                currentVelocity.x + mouseMoveVelocity.x,
                currentVelocity.y, // 保持原有的垂直速度（重力等）
                currentVelocity.z + mouseMoveVelocity.z
        );

        // 可选：限制水平最大速度
        Vec3 horizontalVelocity = new Vec3(newVelocity.x, 0, newVelocity.z);
        double maxHorizontalSpeed = maxMoveSpeed * 1.5; // 允许比单独鼠标移动稍快
        if (horizontalVelocity.length() > maxHorizontalSpeed) {
            Vec3 limitedHorizontal = horizontalVelocity.normalize().scale(maxHorizontalSpeed);
            newVelocity = new Vec3(limitedHorizontal.x, newVelocity.y, limitedHorizontal.z);
        }

        player.setDeltaMovement(newVelocity);
    }



    private static void attemptEnterLockOn(Player player) {
        tabToNextEnemy(player);
        if (targeted != null) {
            lockedOn = true;
        }
    }

    private static void tickLockedOn() {
        list.removeIf(livingEntity -> !livingEntity.isAlive());
        if (targeted != null) {
            // 检查目标是否存活
            if (!targeted.isAlive()) {
                targeted = null;
                lockedOn = false;
                return;
            }

            // 检查距离是否过近（如果启用了距离检查）
            if (LockOn.CLIENT.enableDistanceCheck.get()) {
                Player player = Minecraft.getInstance().player;
                if (player != null) {
                    double distance = player.position().distanceTo(targeted.position());
                    double minDistance = LockOn.CLIENT.minDistance.get();
                    if (distance < minDistance) {
                        targeted = null;
                        lockedOn = false;
                        // 可以添加消息提示
                    }
                }
            }
        }
    }

    // 修改实体过滤条件
    private static final Predicate<LivingEntity> ENTITY_PREDICATE = entity -> {
        if (!entity.isAlive() || !entity.attackable()) {
            return false;
        }

        // 如果配置为锁定所有实体，则不需要额外过滤
        if (LockOn.CLIENT.lockOnAllEntities.get()) {
            return true;
        }

        // 否则只锁定敌人
        return entity instanceof Enemy;
    };

    private static int cycle = -1;

    public static Entity findNearby(Player player) {
        int r = LockOn.ClientConfig.range.get();
        final TargetingConditions ENTITY_CONDITION = TargetingConditions.forCombat().range(r).selector(ENTITY_PREDICATE);

        List<LivingEntity> entities = player.level()
                .getNearbyEntities(LivingEntity.class, ENTITY_CONDITION, player, player.getBoundingBox().inflate(r))
                .stream().filter(player::hasLineOfSight).toList();

        if (entities.isEmpty()) {
            return null;
        }

        // 计算每个实体与玩家视线中心的夹角，找出最接近中心的
        LivingEntity closest = null;
        double minAngle = Double.MAX_VALUE;

        // 获取玩家视线方向向量
        Vec3 lookVec = player.getLookAngle();

        for (LivingEntity entity : entities) {
            // 计算从玩家到实体的向量
            Vec3 toEntity = entity.position()
                    .add(0, entity.getEyeHeight(), 0)
                    .subtract(player.position()
                            .add(0, player.getEyeHeight(), 0))
                    .normalize();

            // 计算与视线方向的夹角
            double dot = lookVec.dot(toEntity);
            double angle = Math.acos(Math.max(-1.0, Math.min(1.0, dot)));

            if (angle < minAngle) {
                minAngle = angle;
                closest = entity;
            }
        }

        if (lockedOn) {
            cycle++;
            if (closest != null && !list.contains(closest)) {
                list.add(closest);
            }

            // 循环现有实体
            if (cycle >= list.size()) {
                cycle = 0;
            }
            return list.isEmpty() ? null : list.get(cycle);
        } else {
            list.clear();
            if (closest != null) {
                list.add(closest);
            }
            return closest;
        }
    }

    private static void tabToNextEnemy(Player player) {
        targeted = findNearby(player);
    }

    private static void leaveLockOn() {
        targeted = null;
        lockedOn = false;
        list.clear();
        cycle = -1;
    }

    public enum Dir {
        up,down,left,right;
    }

    public static void fillTriangles(VertexConsumer builder, Matrix4f matrix4f, float x, float y, float width, float height, float bbHeight, float z, int aarrggbb) {
        float a = (aarrggbb >> 24 & 0xff) / 255f;
        float r = (aarrggbb >> 16 & 0xff) / 255f;
        float g = (aarrggbb >> 8 & 0xff) / 255f;
        float b = (aarrggbb & 0xff) / 255f;

        fillTriangle(builder, matrix4f,x,y, width, height,bbHeight,z, r, g, b, a,Dir.up);
        fillTriangle(builder, matrix4f,x,-y, width, height,bbHeight,z, r, g, b, a,Dir.down);
        fillTriangle(builder, matrix4f,x,0, width, height,bbHeight,z, r, g, b, a,Dir.left);
        fillTriangle(builder, matrix4f,x,0, width, height,bbHeight,z, r, g, b, a,Dir.right);
    }

    public static void fillTriangle(VertexConsumer builder, Matrix4f matrix4f, float x, float y,float width, float height, float z, int aarrggbb,Dir dir) {
        float a = (aarrggbb >> 24 & 0xff) / 255f;
        float r = (aarrggbb >> 16 & 0xff) / 255f;
        float g = (aarrggbb >> 8 & 0xff) / 255f;
        float b = (aarrggbb & 0xff) / 255f;

        fillTriangle(builder, matrix4f,x,y, width, height,0,z, r, g, b, a,dir);
    }

    public static void fillTriangle(VertexConsumer builder, Matrix4f matrix4f, float x, float y, float width, float height,float bbHeight, float z, float r, float g, float b, float a, Dir dir) {
        switch (dir) {
            case up -> {
                builder.vertex(matrix4f, x, y, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x+width/2, y+height, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x-width/2, y+height, z).color(r, g, b, a).endVertex();
            }
            case down -> {
                builder.vertex(matrix4f, x, y, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x+width/2, y-height, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x-width/2, y-height, z).color(r, g, b, a).endVertex();
            }
            case left -> {
                builder.vertex(matrix4f, x - bbHeight, y, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x-  bbHeight-height, y-width/2, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x-  bbHeight-height, y+width/2, z).color(r, g, b, a).endVertex();
            }
            case right -> {
                builder.vertex(matrix4f, x +bbHeight, y, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x+bbHeight+ height, y-width/2, z).color(r, g, b, a).endVertex();
                builder.vertex(matrix4f, x+bbHeight+ height, y+width/2, z).color(r, g, b, a).endVertex();
            }
        }
    }
}
