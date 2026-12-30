package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.*;
import java.util.*;

final class Navigator {
    private final Map<BlockPos,BlockPos> parent=new HashMap<>();
    private final ArrayDeque<BlockPos> queue=new ArrayDeque<>(),steps=new ArrayDeque<>();
    private final BlockPos start;
    private int age;
    private static final int[] HEIGHT={0,1,-1};
    Navigator(BlockPos start){
        this.start=start;
        parent.put(start,start);
        queue.add(start);
    }
    static boolean safe(MinecraftClient c,BlockPos p){
        if(!c.world.isChunkLoaded(p)||!c.world.getWorldBorder().contains(p)) return false;
        BlockState floor=c.world.getBlockState(p.down());
        if(!floor.isSideSolidFullSquare(c.world,p.down(),Direction.UP)||floor.isOf(Blocks.MAGMA_BLOCK)||
            floor.isOf(Blocks.CACTUS)||floor.isOf(Blocks.CAMPFIRE)) return false;
        for(BlockPos b:List.of(p,p.up())){
            BlockState state=c.world.getBlockState(b);
            if(!state.getCollisionShape(c.world,b).isEmpty()||!state.getFluidState().isEmpty()||
                state.isOf(Blocks.FIRE)||state.isOf(Blocks.SOUL_FIRE)||state.isOf(Blocks.POWDER_SNOW)||
                state.isOf(Blocks.SWEET_BERRY_BUSH)) return false;
        }
        return true;
    }
    enum Result { SEARCHING,MOVING,ARRIVED,FAILED }
    Result tick(MinecraftClient c,BlockPos target,BlockState state,Settings cfg){
        if(!steps.isEmpty()){
            BlockPos node=steps.peek();
            var delta=node.toBottomCenterPos().subtract(c.player.getPos());
            if(++age>65||!safe(c,node)) return Result.FAILED;
            if(delta.horizontalLength()<.29&&Math.abs(delta.y)<.2){
                steps.remove();age=0;
                if(steps.isEmpty()) return Result.ARRIVED;
                return Result.MOVING;
            }
            if(delta.horizontalLength()>.16){
                boolean aligned=Aim.turn(c,delta,cfg.turnSpeed,false);
                if(aligned||Math.abs(MathHelper.wrapDegrees(Aim.yaw(delta)-c.player.getYaw()))<18){
                    c.options.forwardKey.setPressed(true);
                    if(delta.y>.45&&c.player.isOnGround()) c.options.jumpKey.setPressed(true);
                }
            }
            return Result.MOVING;
        }
        long deadline=System.nanoTime()+1800000;
        for(int i=0;i<80&&System.nanoTime()<deadline;i++){
            if(queue.isEmpty()||parent.size()>2400) return Result.FAILED;
            BlockPos p=queue.remove();
            if(!p.equals(start)&&Aim.find(c,target,state,p.toBottomCenterPos().add(0,1.62,0))!=null){
                while(!p.equals(start)){steps.addFirst(p);p=parent.get(p);}
                return Result.MOVING;
            }
            for(Direction dir:Direction.Type.HORIZONTAL){
                for(int dy:HEIGHT){
                    BlockPos n=p.offset(dir).up(dy);
                    if(parent.containsKey(n)||!start.isWithinDistance(n,cfg.walkRange)||!safe(c,n)) continue;
                    if(dy>0&&!c.world.isAir(p.up(2))||dy<0&&!c.world.isAir(n.up(2))) continue;
                    parent.put(n,p);
                    queue.add(n);
                    break;
                }
            }
        }
        return Result.SEARCHING;
    }
}
