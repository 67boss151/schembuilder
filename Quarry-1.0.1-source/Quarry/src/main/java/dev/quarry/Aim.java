package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.block.enums.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

record Aim(BlockPos target,BlockHitResult hit,Item item,BlockState desired) {
    private static final Direction[] FACES={Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST,Direction.DOWN};
    private static final double[] HEIGHTS={.5,.23,.77};
    static BlockHitResult ray(MinecraftClient c,Vec3d eye,Vec3d point){
        Vec3d delta=point.subtract(eye);
        if(delta.length()>c.player.getBlockInteractionRange()-.025) return null;
        BlockHitResult hit=c.world.raycast(new RaycastContext(eye,point.add(delta.normalize().multiply(.025)),
            RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,c.player));
        return hit.getType()==HitResult.Type.BLOCK?hit:null;
    }

    static boolean sameFace(BlockHitResult hit,BlockPos pos,Direction face){
        return hit!=null&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos)&&hit.getSide()==face;
    }

    static Aim find(MinecraftClient c,BlockPos p,BlockState desired,Vec3d eye){
        if(!c.world.isChunkLoaded(p)||!c.world.getWorldBorder().contains(p)||
           !eye.isInRange(p.toCenterPos(),c.player.getBlockInteractionRange()+.9)) return null;
        BlockState now=c.world.getBlockState(p);
        boolean mine=desired==null;
        if(mine&&BlockPos.ofFloored(eye.add(0,-1.62,0)).down().equals(p)) return null;
        boolean fill=!mine&&Materials.needsWater(desired,now)&&now.isOf(desired.getBlock());
        boolean merge=!mine&&now.isOf(desired.getBlock())&&Materials.need(desired,now)>0;
        boolean direct=mine||merge||fill;
        Item item=mine?Items.AIR:fill?Items.WATER_BUCKET:Materials.item(desired);
        if(!direct&&!now.isReplaceable()) return null;
        if(!mine&&(!direct||merge)&&item!=Items.WATER_BUCKET){
            if(Materials.secondary(desired)||!desired.canPlaceAt(c.world,p)) return null;
            if(new Box(p).intersects(new Box(eye.x-.3,eye.y-1.62,eye.z-.3,eye.x+.3,eye.y+.16,eye.z+.3))) return null;
        }
        for(Direction face:FACES){
            BlockPos support=direct?p:p.offset(face.getOpposite());
            BlockState base=c.world.getBlockState(support);
            if(!direct&&base.isReplaceable()) continue;
            var shape=base.getOutlineShape(c.world,support);
            if(shape.isEmpty()) continue;
            Box b=shape.getBoundingBox().offset(support);
            for(double h:HEIGHTS){
                var center=b.getCenter();
                Vec3d point=new Vec3d(center.x+face.getOffsetX()*b.getLengthX()*.5,
                        face.getOffsetY()==0?b.minY+h*b.getLengthY():center.y+face.getOffsetY()*b.getLengthY()*.5,
                        center.z+face.getOffsetZ()*b.getLengthZ()*.5);
                BlockHitResult hit=ray(c,eye,point);
                if(sameFace(hit,support,face)){
                    Aim aim=new Aim(p,hit,item,desired);
                    if(mine||aim.predict(c,hit,eye,false)) return aim;
                }
                if(face.getAxis().isVertical()) break;
            }
        }
        return null;
    }

    boolean predict(MinecraftClient c,BlockHitResult actual,Vec3d eye,boolean live){
        BlockState now=c.world.getBlockState(target);
        if(item==Items.WATER_BUCKET){
            if(actual.getBlockPos().equals(target)) return Materials.needsWater(desired,now)
                &&now.contains(Properties.WATERLOGGED)&&now.with(Properties.WATERLOGGED,true)==desired;
            return desired.isOf(Blocks.WATER)&&desired.getFluidState().isStill()&&
                actual.getBlockPos().offset(actual.getSide()).equals(target)&&now.isAir()&&
                !c.world.getBlockState(actual.getBlockPos()).contains(Properties.WATERLOGGED);
        }
        if(!(item instanceof BlockItem bi)) return false;
        Vec3d delta=actual.getPos().subtract(eye);
        float yaw=yaw(delta);
        ItemPlacementContext context=live?new ItemPlacementContext(c.player,Hand.MAIN_HAND,c.player.getMainHandStack(),actual):
            new ItemPlacementContext(c.player,Hand.MAIN_HAND,new ItemStack(item),actual){
                public Direction getHorizontalPlayerFacing(){return Direction.fromHorizontalDegrees(yaw);}
                public Direction getPlayerLookDirection(){return Direction.getFacing(delta);}
                public Direction getVerticalPlayerLookDirection(){return delta.y>0?Direction.UP:Direction.DOWN;}
                public float getPlayerYaw(){return yaw;}
            };
        context=bi.getPlacementContext(context);
        if(context==null||!context.getBlockPos().equals(target)||!context.canPlace()) return false;
        BlockState proposed=bi.getBlock().getPlacementState(context);
        return compatible(desired,proposed);
    }

    static boolean compatible(BlockState want,BlockState placed){
        if(placed==null||!placed.isOf(want.getBlock())) return false;
        if(Materials.wet(want)&&!Materials.wet(placed)) placed=placed.with(Properties.WATERLOGGED,true);
        if(want.getOrEmpty(Properties.SLAB_TYPE).orElse(null)==SlabType.DOUBLE) return true;
        if(Materials.units(want)>1&&Materials.units(placed)<Materials.units(want)) return true;
        // These properties are recomputed by vanilla when the neighbors arrive.
        if(want.contains(Properties.STAIR_SHAPE)) placed=placed.with(Properties.STAIR_SHAPE,want.get(Properties.STAIR_SHAPE));
        if(want.contains(Properties.CHEST_TYPE)&&placed.get(Properties.CHEST_TYPE)==ChestType.SINGLE)
            placed=placed.with(Properties.CHEST_TYPE,want.get(Properties.CHEST_TYPE));
        if(want.getBlock() instanceof ConnectingBlock||want.getBlock() instanceof WallBlock||
                want.getBlock() instanceof RedstoneWireBlock) return true;
        return want==placed;
    }
    static float yaw(Vec3d v){return (float)Math.toDegrees(Math.atan2(-v.x,v.z));}
    static boolean turn(MinecraftClient c,Vec3d delta,int speed,boolean pitch){
        var player=c.player;
        float dy=MathHelper.wrapDegrees(yaw(delta)-player.getYaw());
        float dp=pitch?(float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalLength()))-player.getPitch():0;
        float distance=(float)Math.hypot(dy,dp);
        float scale=distance<=.65f?1:Math.min(.52f,speed/distance);
        player.setYaw(player.getYaw()+dy*scale);
        player.setPitch(MathHelper.clamp(player.getPitch()+dp*scale,-90,90));
        return distance<=.65f;
    }
}
