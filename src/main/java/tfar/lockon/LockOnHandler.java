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
import net.minecraftforge.common.MinecraftForge;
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
    public static KeyMapping TOGGLE_FLIGHT_CONTROL_MODE; // R键 - 切换飞行控制模式
    public static KeyMapping TOGGLE_MOUSE_MOVEMENT; // T键 - 快速切换鼠标控制
    public static KeyMapping TOGGLE_DIRECT_MOUSE_FLIGHT; // 默认无绑定 - 直接开启鼠标飞行控制

    public static List<LivingEntity> list = new ArrayList<>();

    private static final Minecraft mc = Minecraft.getInstance();

    // 锁定状态下的鼠标输入处理
    private static boolean isProcessingLockOnInput = false;
    private static double accumulatedMouseX = 0.0;
    private static double accumulatedMouseY = 0.0;

    // 平滑视角相关变量
    private static double currentYaw = 0.0;
    private static double currentPitch = 0.0;
    private static double targetYaw = 0.0;
    private static double targetPitch = 0.0;
    private static boolean smoothingInitialized = false;
    private static long lastSmoothLookAtNanos = 0L;

    // 飞行控制模式：true=上下左右模式，false=前后左右模式
    private static boolean flyingVerticalMode = true;

    // 鼠标控制移动功能临时开关状态
    private static boolean mouseMovementTempEnabled = true;
    private static boolean directMouseFlightControl = false;

    // 移动速度系数
    private static final float DEFAULT_SPEED_MULTIPLIER = 2.0f;
    private static final Vec3 WORLD_UP = new Vec3(0, 1, 0);
    private static double lockOnTargetDistance = -1.0;

    public static void client(FMLClientSetupEvent e) {
        EVENT_BUS.addListener(LockOnHandler::logOff);
        EVENT_BUS.addListener(LockOnHandler::tick);
        EVENT_BUS.addListener(LockOnHandler::renderTick);

        // 初始化飞行控制模式为配置文件中的默认值
        e.enqueueWork(() -> {
            flyingVerticalMode = LockOn.CLIENT.defaultFlyingVerticalMode.get();
        });
    }

    public static void keyBind(RegisterKeyMappingsEvent e) {
        LOCK_ON = new KeyMapping("key." + MODID + ".lock_on", GLFW.GLFW_KEY_O, "key.categories." + MODID);
        TAB = new KeyMapping("key." + MODID + ".tab", GLFW.GLFW_KEY_TAB, "key.categories." + MODID);
        TOGGLE_FLIGHT_CONTROL_MODE = new KeyMapping("key." + MODID + ".toggle_flight_control", GLFW.GLFW_KEY_R, "key.categories." + MODID);
        TOGGLE_MOUSE_MOVEMENT = new KeyMapping("key." + MODID + ".toggle_mouse_movement", GLFW.GLFW_KEY_T, "key.categories." + MODID);
        TOGGLE_DIRECT_MOUSE_FLIGHT = new KeyMapping("key." + MODID + ".toggle_direct_mouse_flight", GLFW.GLFW_KEY_UNKNOWN, "key.categories." + MODID);
        e.register(LOCK_ON);
        e.register(TAB);
        e.register(TOGGLE_FLIGHT_CONTROL_MODE);
        e.register(TOGGLE_MOUSE_MOVEMENT);
        e.register(TOGGLE_DIRECT_MOUSE_FLIGHT);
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

            // 处理飞行控制模式切换
            while (TOGGLE_FLIGHT_CONTROL_MODE.consumeClick()) {
                if (LockOn.CLIENT.enableFlightControlToggle.get()) {
                    Player player = Minecraft.getInstance().player;
                    if (player != null) {
                        if (!lockedOn && !directMouseFlightControl) {
                            // 需要锁定状态或自由鼠标飞行控制状态
                            player.displayClientMessage(
                                    net.minecraft.network.chat.Component.translatable("lockon.message.flight_control.lock_required"), true
                            );
                        } else if (!player.getAbilities().flying) {
                            // 需要飞行状态
                            player.displayClientMessage(
                                    net.minecraft.network.chat.Component.translatable("lockon.message.flight_control.ground_only"), true
                            );
                        } else {
                            // 切换模式
                            flyingVerticalMode = !flyingVerticalMode;
                            String messageKey = flyingVerticalMode ?
                                    "lockon.message.flight_control.vertical" :
                                    "lockon.message.flight_control.horizontal";
                            player.displayClientMessage(
                                    net.minecraft.network.chat.Component.translatable(messageKey), true
                            );

                            // 触发事件
                            MinecraftForge.EVENT_BUS.post(new LockOnEvents.FlightControlModeToggleEvent(flyingVerticalMode));
                        }
                    }
                }
            }

            // 处理鼠标移动功能快速切换
            while (TOGGLE_MOUSE_MOVEMENT.consumeClick()) {
                if (LockOn.CLIENT.enableMouseMovementToggle.get()) {
                    mouseMovementTempEnabled = !mouseMovementTempEnabled;
                    // 添加提示消息
                    if (Minecraft.getInstance().player != null) {
                        String messageKey = mouseMovementTempEnabled ?
                                "lockon.message.mouse_movement.enabled" :
                                "lockon.message.mouse_movement.disabled";
                        Minecraft.getInstance().player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable(messageKey), true
                        );

                        // 触发事件
                        MinecraftForge.EVENT_BUS.post(new LockOnEvents.MouseMovementToggleEvent(mouseMovementTempEnabled));
                    }
                }
            }

            while (TOGGLE_DIRECT_MOUSE_FLIGHT.consumeClick()) {
                Player player = Minecraft.getInstance().player;
                if (player != null) {
                    if (!directMouseFlightControl && !player.getAbilities().flying) {
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable("lockon.message.direct_mouse_flight.ground_only"), true
                        );
                    } else {
                        directMouseFlightControl = !directMouseFlightControl;
                        if (directMouseFlightControl && lockedOn) {
                            leaveLockOn();
                        }
                        if (!directMouseFlightControl) {
                            clearMouseInput();
                        }

                        String messageKey = directMouseFlightControl ?
                                "lockon.message.direct_mouse_flight.enabled" :
                                "lockon.message.direct_mouse_flight.disabled";
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable(messageKey), true
                        );
                    }
                }
            }

            tickLockedOn();
            updateLockOnDistanceFromManualMovement(Minecraft.getInstance().player);
            processLockOnMovement(Minecraft.getInstance().player);
        }
    }

    private static void renderTick(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            updateLockedCamera(Minecraft.getInstance().player);
        }
    }

    private static void updateLockedCamera(Player player) {
        if (!lockedOn || targeted == null || player == null || mc.isPaused()) {
            lastSmoothLookAtNanos = 0L;
            return;
        }

        long now = Util.getNanos();
        double tickScale = lastSmoothLookAtNanos == 0L ? 1.0 : (now - lastSmoothLookAtNanos) / 50_000_000.0;
        lastSmoothLookAtNanos = now;
        tickScale = Math.max(0.05, Math.min(3.0, tickScale));
        applySmoothLookAt(player, tickScale);
    }

    private static void logOff(ClientPlayerNetworkEvent.LoggingOut e) {
        leaveLockOn();
        directMouseFlightControl = false;
        clearMouseInput();
    }

    public static boolean lockedOn;
    private static Entity targeted;

    public static boolean lockY = true;

    /**
     * KubeJS接口：获取当前是否处于锁定状态
     * @return 是否处于锁定状态
     */
    public static boolean isLockedOn() {
        return lockedOn;
    }

    /**
     * KubeJS接口：获取当前锁定的目标
     * @return 当前锁定的目标实体，如果没有锁定则返回null
     */
    public static Entity getLockedTarget() {
        return targeted;
    }

    /**
     * KubeJS接口：强制解除锁定
     */
    public static void forceUnlock() {
        leaveLockOn();
    }

    /**
     * KubeJS接口：获取当前飞行控制模式
     * @return true=上下左右模式，false=前后左右模式
     */
    public static boolean getFlyingVerticalMode() {
        return flyingVerticalMode;
    }

    /**
     * KubeJS接口：设置飞行控制模式
     * @param verticalMode true=上下左右模式，false=前后左右模式
     */
    public static void setFlyingVerticalMode(boolean verticalMode) {
        flyingVerticalMode = verticalMode;
    }

    /**
     * KubeJS接口：获取鼠标移动功能的临时启用状态
     * @return 是否临时启用鼠标移动功能
     */
    public static boolean getMouseMovementTempEnabled() {
        return mouseMovementTempEnabled;
    }

    /**
     * KubeJS接口：设置鼠标移动功能的临时启用状态
     * @param enabled 是否临时启用鼠标移动功能
     */
    public static void setMouseMovementTempEnabled(boolean enabled) {
        mouseMovementTempEnabled = enabled;
    }

    /**
     * KubeJS接口：尝试锁定指定实体
     * @param entity 要锁定的实体
     * @return 是否成功锁定
     */
    public static boolean tryLockOnEntity(Entity entity) {
        Player player = Minecraft.getInstance().player;
        if (player == null || entity == null || !entity.isAlive()) {
            return false;
        }

        // 检查距离
        double distance = player.position().distanceTo(entity.position());
        if (distance > LockOn.ClientConfig.range.get()) {
            return false;
        }

        // 检查视线（如果启用）
        if (LockOn.ClientConfig.requireLineOfSight.get() && !player.hasLineOfSight(entity)) {
            return false;
        }

        // 设置锁定
        targeted = entity;
        lockedOn = true;
        directMouseFlightControl = false;
        smoothingInitialized = false; // 重置平滑
        lastSmoothLookAtNanos = 0L;
        updateLockOnTargetDistance(player);

        // 添加到列表
        if (entity instanceof LivingEntity livingEntity) {
            if (!list.contains(livingEntity)) {
                list.add(livingEntity);
            }
        }

        return true;
    }

    public static boolean handleKeyPress(Player player, double deltaX, double deltaY) {
        if (player != null && !mc.isPaused()) {
            if (lockedOn && targeted != null) {
                // 锁定状态下，将鼠标输入转换为玩家移动
                isProcessingLockOnInput = true;
                accumulatedMouseX += deltaX;
                accumulatedMouseY += deltaY;
                return true;
            }

            if (directMouseFlightControl && player.getAbilities().flying) {
                isProcessingLockOnInput = true;
                accumulatedMouseX += deltaX;
                accumulatedMouseY += deltaY;
                return true;
            }
        }
        return false;
    }

    private static void applySmoothLookAt(Player player, double tickScale) {
        if (targeted == null) return;

        // 计算目标角度
        Vec3 targetPos = targeted.position().add(0, targeted.getEyeHeight(), 0);
        Vec3 targetVec = targetPos.subtract(player.position().add(0, player.getEyeHeight(), 0)).normalize();
        double newTargetYaw = Mth.wrapDegrees(Math.atan2(-targetVec.x, targetVec.z) * 180 / Math.PI);
        double newTargetPitch = -Math.atan2(targetVec.y, targetVec.horizontalDistance()) * 180 / Math.PI;

        // 初始化平滑系统
        if (!smoothingInitialized) {
            currentYaw = player.getYRot();
            currentPitch = player.getXRot();
            targetYaw = newTargetYaw;
            targetPitch = newTargetPitch;
            smoothingInitialized = true;
        } else {
            targetYaw = newTargetYaw;
            targetPitch = newTargetPitch;
        }

        if (!LockOn.CLIENT.enableSmoothLookAt.get()) {
            currentYaw = targetYaw;
            currentPitch = targetPitch;
            applyCameraRotation(player, currentYaw, currentPitch);
            return;
        }

        // 获取平滑参数
        double smoothness = LockOn.CLIENT.viewSmoothness.get();
        double maxTurnSpeed = LockOn.CLIENT.maxTurnSpeed.get() * tickScale;
        double frameSmoothness = 1.0 - Math.pow(1.0 - smoothness, tickScale);

        // 计算角度差
        double yawDiff = Mth.wrapDegrees(targetYaw - currentYaw);
        double pitchDiff = targetPitch - currentPitch;

        double yawStep = yawDiff * frameSmoothness;
        double pitchStep = pitchDiff * frameSmoothness;

        // 限制最终转向速度
        if (Math.abs(yawStep) > maxTurnSpeed) {
            yawStep = Math.signum(yawStep) * maxTurnSpeed;
        }
        if (Math.abs(pitchStep) > maxTurnSpeed) {
            pitchStep = Math.signum(pitchStep) * maxTurnSpeed;
        }

        // 应用平滑
        currentYaw += yawStep;
        currentPitch += pitchStep;

        // 限制俯仰角
        currentPitch = Mth.clamp(currentPitch, -90.0, 90.0);

        // 应用到玩家
        applyCameraRotation(player, currentYaw, currentPitch);
    }

    private static void applyCameraRotation(Player player, double yaw, double pitch) {
        player.setYRot((float) yaw);
        player.setXRot((float) pitch);
        player.yRotO = (float) yaw;
        player.xRotO = (float) pitch;
    }

    private static void processLockOnMovement(Player player) {
        if (player == null || !isProcessingLockOnInput) return;

        boolean lockOnMouseMovement = lockedOn && targeted != null;
        boolean directMouseFlightMovement = directMouseFlightControl && player.getAbilities().flying;
        if (!lockOnMouseMovement && !directMouseFlightMovement) {
            clearMouseInput();
            return;
        }

        // 检查是否启用了鼠标移动功能（配置文件 && 临时开关）
        if (!LockOn.CLIENT.enableMouseMovement.get() || !mouseMovementTempEnabled) {
            // 重置累积的输入
            clearMouseInput();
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
            } else if (lockOnMouseMovement) {
                addGroundMovement(player, moveX, moveY, maxMoveSpeed, moveLength);
            }
        }

        // 重置累积的输入
        clearMouseInput();
    }

    private static void clearMouseInput() {
        accumulatedMouseX = 0.0;
        accumulatedMouseY = 0.0;
        isProcessingLockOnInput = false;
    }

    private static void addFlyingMovement(Player player, double moveX, double moveY, float maxMoveSpeed, double moveLength) {
        if (flyingVerticalMode && LockOn.CLIENT.sphericalFlyingVerticalMovement.get() && targeted != null) {
            addSphericalFlyingMovement(player, moveX, moveY, maxMoveSpeed, moveLength);
            return;
        }

        Vec3 horizontalMove;
        Vec3 verticalMove;

        if (flyingVerticalMode) {
            // 上下左右模式（原飞行模式）
            Vec3 right = getLockOnHorizontalRight(player);
            Vec3 up = new Vec3(0, 0.5, 0); // 垂直方向

            // 计算鼠标移动向量：鼠标左右控制水平移动，上下控制垂直移动
            horizontalMove = right.scale(moveX);
            verticalMove = up.scale(-moveY); // 负号使鼠标向上时玩家向上移动
        } else {
            // 前后左右模式（类似地面模式但支持3D移动）
            Vec3 forward = getLockOnHorizontalForward(player);
            Vec3 right = getLockOnHorizontalRight(player);

            // 计算鼠标移动向量：鼠标左右控制左右移动，上下控制前后移动
            horizontalMove = right.scale(moveX);
            verticalMove = forward.scale(-moveY); // 负号使鼠标向上时玩家向前移动
        }

        Vec3 mouseMove = horizontalMove.add(verticalMove);

        // 使用配置中的移动缩放
        double finalSpeedFactor = Math.min(moveLength, maxMoveSpeed) * LockOn.CLIENT.flyingMovementScale.get();

        // 计算鼠标移动产生的速度增量
        Vec3 mouseMoveVelocity = mouseMove.normalize().scale(finalSpeedFactor);

        // **添加**到现有速度，而不是替换
        Vec3 currentVelocity = player.getDeltaMovement();
        Vec3 newVelocity = currentVelocity.add(mouseMoveVelocity);

        if (flyingVerticalMode && shouldMaintainLockOnDistance(player)) {
            newVelocity = applyLockOnDistanceCorrection(player, newVelocity, maxMoveSpeed);
        }

        // 可选：限制最大速度以防止过快
        double maxTotalSpeed = maxMoveSpeed * 2.0; // 允许比单独鼠标移动更快
        if (newVelocity.length() > maxTotalSpeed) {
            newVelocity = newVelocity.normalize().scale(maxTotalSpeed);
        }

        player.setDeltaMovement(newVelocity);
    }

    private static void addSphericalFlyingMovement(Player player, double moveX, double moveY, float maxMoveSpeed, double moveLength) {
        Vec3 targetCenter = getTargetCenter(targeted);
        Vec3 playerPoint = getPlayerOrbitPoint(player);
        Vec3 radiusVector = playerPoint.subtract(targetCenter);
        double currentDistance = radiusVector.length();

        if (currentDistance < 1.0E-4) {
            return;
        }

        if (lockOnTargetDistance <= 0) {
            lockOnTargetDistance = currentDistance;
        }

        Vec3 radial = radiusVector.scale(1.0 / currentDistance);
        Vec3 horizontalTangent = WORLD_UP.cross(radial);
        if (horizontalTangent.lengthSqr() < 1.0E-6) {
            horizontalTangent = getHorizontalRightFromYaw(player);
        } else {
            horizontalTangent = horizontalTangent.normalize();
        }

        Vec3 verticalTangent = WORLD_UP.subtract(radial.scale(WORLD_UP.dot(radial)));
        if (verticalTangent.lengthSqr() < 1.0E-6) {
            verticalTangent = radial.cross(horizontalTangent);
        }
        verticalTangent = verticalTangent.normalize();

        Vec3 mouseMove = horizontalTangent.scale(moveX).add(verticalTangent.scale(-moveY));
        if (mouseMove.lengthSqr() < 1.0E-8) {
            return;
        }

        double finalSpeedFactor = Math.min(moveLength, maxMoveSpeed) * LockOn.CLIENT.flyingMovementScale.get();
        Vec3 mouseMoveVelocity = mouseMove.normalize().scale(finalSpeedFactor);

        Vec3 currentVelocity = player.getDeltaMovement();
        Vec3 newVelocity = currentVelocity.add(mouseMoveVelocity);
        if (shouldMaintainLockOnDistance(player)) {
            newVelocity = applyLockOnDistanceCorrection(player, newVelocity, maxMoveSpeed);
        }

        double maxTotalSpeed = maxMoveSpeed * 2.0;
        if (newVelocity.length() > maxTotalSpeed) {
            newVelocity = newVelocity.normalize().scale(maxTotalSpeed);
        }

        player.setDeltaMovement(newVelocity);
    }

    private static Vec3 getTargetCenter(Entity entity) {
        return entity.position().add(0, entity.getEyeHeight(), 0);
    }

    private static Vec3 getPlayerOrbitPoint(Player player) {
        return player.position().add(0, player.getEyeHeight(), 0);
    }

    private static Vec3 getLockOnHorizontalForward(Player player) {
        if (targeted != null) {
            Vec3 toTarget = getTargetCenter(targeted).subtract(getPlayerOrbitPoint(player)).multiply(1, 0, 1);
            if (toTarget.lengthSqr() > 1.0E-6) {
                return toTarget.normalize();
            }
        }

        Vec3 forward = player.getLookAngle().multiply(1, 0, 1);
        if (forward.lengthSqr() > 1.0E-6) {
            return forward.normalize();
        }

        double yawRadians = Math.toRadians(player.getYRot());
        return new Vec3(-Math.sin(yawRadians), 0, Math.cos(yawRadians)).normalize();
    }

    private static Vec3 getLockOnHorizontalRight(Player player) {
        Vec3 right = getLockOnHorizontalForward(player).cross(WORLD_UP);
        if (right.lengthSqr() < 1.0E-6) {
            return getHorizontalRightFromYaw(player);
        }
        return right.normalize();
    }

    private static Vec3 getHorizontalRightFromYaw(Player player) {
        double yawRadians = Math.toRadians(player.getYRot());
        Vec3 forward = new Vec3(-Math.sin(yawRadians), 0, Math.cos(yawRadians));
        if (forward.lengthSqr() < 1.0E-6) {
            return new Vec3(1, 0, 0);
        }
        return forward.normalize().cross(WORLD_UP).normalize();
    }

    private static void updateLockOnTargetDistance(Player player) {
        if (player != null && targeted != null) {
            lockOnTargetDistance = getPlayerOrbitPoint(player).distanceTo(getTargetCenter(targeted));
        }
    }

    private static void updateLockOnDistanceFromManualMovement(Player player) {
        if (lockedOn && player != null && targeted != null && LockOn.CLIENT.maintainLockOnDistance.get() && isManualWASDMovementActive()) {
            updateLockOnTargetDistance(player);
        }
    }

    private static boolean shouldMaintainLockOnDistance(Player player) {
        if (!LockOn.CLIENT.maintainLockOnDistance.get() || targeted == null) {
            return false;
        }

        if (isManualWASDMovementActive()) {
            updateLockOnTargetDistance(player);
            return false;
        }

        if (lockOnTargetDistance <= 0) {
            updateLockOnTargetDistance(player);
        }
        return lockOnTargetDistance > 0;
    }

    private static boolean isManualWASDMovementActive() {
        return mc.options.keyUp.isDown()
                || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown()
                || mc.options.keyRight.isDown();
    }

    private static Vec3 applyLockOnDistanceCorrection(Player player, Vec3 velocity, float maxMoveSpeed) {
        Vec3 targetCenter = getTargetCenter(targeted);
        Vec3 playerPoint = getPlayerOrbitPoint(player);
        Vec3 radiusVector = playerPoint.subtract(targetCenter);
        double currentDistance = radiusVector.length();

        if (currentDistance < 1.0E-4 || lockOnTargetDistance <= 0) {
            return velocity;
        }

        Vec3 radial = radiusVector.scale(1.0 / currentDistance);
        Vec3 tangentialVelocity = velocity.subtract(radial.scale(velocity.dot(radial)));

        double distanceError = currentDistance - lockOnTargetDistance;
        double maxCorrection = Math.max(0.02, maxMoveSpeed * LockOn.CLIENT.flyingMovementScale.get());
        double correctionAmount = Mth.clamp(distanceError * 0.25, -maxCorrection, maxCorrection);

        return tangentialVelocity.add(radial.scale(-correctionAmount));
    }

    private static void addGroundMovement(Player player, double moveX, double moveY, float maxMoveSpeed, double moveLength) {
        // 地面移动始终保持前后左右模式
        Vec3 forward = getLockOnHorizontalForward(player);
        Vec3 right = getLockOnHorizontalRight(player);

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

    // 修改 attemptEnterLockOn 方法
    private static void attemptEnterLockOn(Player player) {
        Entity previousTarget = targeted;
        tabToNextEnemy(player);
        if (targeted != null) {
            lockedOn = true;
            directMouseFlightControl = false;
            smoothingInitialized = false; // 重置平滑
            lastSmoothLookAtNanos = 0L;
            updateLockOnTargetDistance(player);

            // 触发锁定事件
            if (previousTarget != targeted) {
                if (previousTarget == null) {
                    MinecraftForge.EVENT_BUS.post(new LockOnEvents.LockOnTargetEvent(targeted));
                } else {
                    MinecraftForge.EVENT_BUS.post(new LockOnEvents.SwitchTargetEvent(previousTarget, targeted));
                }
            }
        }
    }

    private static void tickLockedOn() {
        list.removeIf(livingEntity -> !livingEntity.isAlive());
        if (targeted != null) {
            // 检查目标是否存活
            if (!targeted.isAlive()) {
                targeted = null;
                lockedOn = false;
                smoothingInitialized = false;
                lastSmoothLookAtNanos = 0L;
                lockOnTargetDistance = -1.0;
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
                        smoothingInitialized = false;
                        lastSmoothLookAtNanos = 0L;
                        lockOnTargetDistance = -1.0;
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

    // 修改 tabToNextEnemy 方法
    private static void tabToNextEnemy(Player player) {
        Entity previousTarget = targeted;
        targeted = findNearby(player);
        updateLockOnTargetDistance(player);

        // 如果切换了目标，触发切换事件
        if (lockedOn && previousTarget != targeted && targeted != null) {
            MinecraftForge.EVENT_BUS.post(new LockOnEvents.SwitchTargetEvent(previousTarget, targeted));
        }
    }

    // 修改 leaveLockOn 方法
    private static void leaveLockOn() {
        Entity previousTarget = targeted;
        targeted = null;
        lockedOn = false;
        list.clear();
        cycle = -1;
        smoothingInitialized = false;
        lastSmoothLookAtNanos = 0L;
        lockOnTargetDistance = -1.0;
        clearMouseInput();

        // 触发解锁事件
        if (previousTarget != null) {
            MinecraftForge.EVENT_BUS.post(new LockOnEvents.UnlockTargetEvent(previousTarget));
        }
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
