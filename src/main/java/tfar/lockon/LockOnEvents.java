package tfar.lockon;

import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.Event;

/**
 * 锁定系统相关的事件类，用于KubeJS监听
 */
@OnlyIn(Dist.CLIENT)
public class LockOnEvents {
    
    /**
     * 锁定目标事件
     */
    public static class LockOnTargetEvent extends Event {
        private final Entity target;
        
        public LockOnTargetEvent(Entity target) {
            this.target = target;
        }
        
        public Entity getTarget() {
            return target;
        }
        
        public int getTargetId() {
            return target.getId();
        }
        
        public String getTargetType() {
            return target.getType().toString();
        }
        
        public String getTargetName() {
            return target.getName().getString();
        }
    }
    
    /**
     * 解除锁定事件
     */
    public static class UnlockTargetEvent extends Event {
        private final Entity previousTarget;
        
        public UnlockTargetEvent(Entity previousTarget) {
            this.previousTarget = previousTarget;
        }
        
        public Entity getPreviousTarget() {
            return previousTarget;
        }
        
        public int getPreviousTargetId() {
            return previousTarget != null ? previousTarget.getId() : -1;
        }
    }
    
    /**
     * 切换目标事件
     */
    public static class SwitchTargetEvent extends Event {
        private final Entity previousTarget;
        private final Entity newTarget;
        
        public SwitchTargetEvent(Entity previousTarget, Entity newTarget) {
            this.previousTarget = previousTarget;
            this.newTarget = newTarget;
        }
        
        public Entity getPreviousTarget() {
            return previousTarget;
        }
        
        public Entity getNewTarget() {
            return newTarget;
        }
        
        public int getPreviousTargetId() {
            return previousTarget != null ? previousTarget.getId() : -1;
        }
        
        public int getNewTargetId() {
            return newTarget != null ? newTarget.getId() : -1;
        }
    }
}
