package tfar.lockon;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.Minecraft;

/**
 * KubeJS集成类，提供锁定系统的JavaScript接口
 */
public class LockOnKubeJSIntegration {
    
    /**
     * 检查是否处于锁定状态
     * @return 锁定状态
     */
    public static boolean isLockedOn() {
        return LockOnHandler.isLockedOn();
    }
    
    /**
     * 获取当前锁定的目标
     * @return 锁定目标的实体ID，如果没有锁定则返回-1
     */
    public static int getLockedTargetId() {
        Entity target = LockOnHandler.getLockedTarget();
        return target != null ? target.getId() : -1;
    }
    
    /**
     * 获取当前锁定目标的类型名称
     * @return 目标类型名称，如果没有锁定则返回null
     */
    public static String getLockedTargetType() {
        Entity target = LockOnHandler.getLockedTarget();
        return target != null ? target.getType().toString() : null;
    }
    
    /**
     * 获取锁定目标的名称
     * @return 目标名称，如果没有锁定则返回null
     */
    public static String getLockedTargetName() {
        Entity target = LockOnHandler.getLockedTarget();
        return target != null ? target.getName().getString() : null;
    }
    
    /**
     * 强制解除锁定
     */
    public static void unlock() {
        LockOnHandler.forceUnlock();
    }
    
    /**
     * 尝试锁定指定ID的实体
     * @param entityId 实体ID
     * @return 是否成功锁定
     */
    public static boolean lockOnEntityById(int entityId) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return false;
        
        Entity entity = player.level().getEntity(entityId);
        if (entity instanceof LivingEntity) {
            return LockOnHandler.tryLockOnEntity(entity);
        }
        return false;
    }
    
    /**
     * 获取锁定目标与玩家的距离
     * @return 距离，如果没有锁定则返回-1
     */
    public static double getDistanceToTarget() {
        Entity target = LockOnHandler.getLockedTarget();
        Player player = Minecraft.getInstance().player;
        if (target != null && player != null) {
            return player.position().distanceTo(target.position());
        }
        return -1.0;
    }
    
    /**
     * 检查目标是否在视线内
     * @return 是否在视线内，如果没有锁定则返回false
     */
    public static boolean hasLineOfSightToTarget() {
        Entity target = LockOnHandler.getLockedTarget();
        Player player = Minecraft.getInstance().player;
        if (target != null && player != null) {
            return player.hasLineOfSight(target);
        }
        return false;
    }
    
    /**
     * 获取锁定目标的生命值
     * @return 生命值，如果没有锁定或目标不是生物则返回-1
     */
    public static float getTargetHealth() {
        Entity target = LockOnHandler.getLockedTarget();
        if (target instanceof LivingEntity livingEntity) {
            return livingEntity.getHealth();
        }
        return -1.0f;
    }
    
    /**
     * 获取锁定目标的最大生命值
     * @return 最大生命值，如果没有锁定或目标不是生物则返回-1
     */
    public static float getTargetMaxHealth() {
        Entity target = LockOnHandler.getLockedTarget();
        if (target instanceof LivingEntity livingEntity) {
            return livingEntity.getMaxHealth();
        }
        return -1.0f;
    }
    
    /**
     * 获取锁定目标的生命值百分比
     * @return 生命值百分比 (0.0-1.0)，如果没有锁定或目标不是生物则返回-1
     */
    public static float getTargetHealthPercentage() {
        Entity target = LockOnHandler.getLockedTarget();
        if (target instanceof LivingEntity livingEntity) {
            return livingEntity.getHealth() / livingEntity.getMaxHealth();
        }
        return -1.0f;
    }
    
    /**
     * 检查锁定目标是否死亡
     * @return 是否死亡，如果没有锁定则返回true
     */
    public static boolean isTargetDead() {
        Entity target = LockOnHandler.getLockedTarget();
        return target == null || !target.isAlive();
    }
    
    /**
     * 获取配置信息
     */
    public static class Config {
        
        /**
         * 获取锁定范围
         */
        public static int getLockOnRange() {
            return LockOn.ClientConfig.range.get();
        }
        
        /**
         * 检查是否启用鼠标移动
         */
        public static boolean isMouseMovementEnabled() {
            return LockOn.CLIENT.enableMouseMovement.get();
        }
        
        /**
         * 检查是否启用平滑视角
         */
        public static boolean isSmoothLookAtEnabled() {
            return LockOn.CLIENT.enableSmoothLookAt.get();
        }
        
        /**
         * 获取视角平滑度
         */
        public static double getViewSmoothness() {
            return LockOn.CLIENT.viewSmoothness.get();
        }
        
        /**
         * 检查是否可以锁定所有实体
         */
        public static boolean canLockOnAllEntities() {
            return LockOn.CLIENT.lockOnAllEntities.get();
        }
    }
}
