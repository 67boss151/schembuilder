package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import java.util.*;

final class Survey {
    final Blueprint plan;
    final BlockPos origin;
    final Area area;
    final Set<String> skip=new HashSet<>();
    final BitSet pending=new BitSet(),unknown=new BitSet(),ignored=new BitSet();
    final Map<Item,Integer> totals=new HashMap<>(),needed=new HashMap<>();
    final BlockState[] previous;
    final int size;
    int cursor,passes;
    boolean dirty=true;
    long nextScan;
    List<Materials.Line> lines=List.of();

    Survey(Blueprint plan,BlockPos origin,Area area,Settings cfg){
        this.plan=plan;this.origin=origin;this.area=area;
        size=plan==null?area.volume():plan.ordered.size();
        if(size<1) throw new IllegalArgumentException("Invalid area");
        previous=plan==null?null:new BlockState[size];
        for(String id:cfg.skip.split(",")){
            String key=id.trim().toLowerCase(Locale.ROOT);
            skip.add(key.contains(":")?key:"minecraft:"+key);
        }
    }
    BlockPos pos(int i){return plan==null?area.at(i):origin.add(plan.ordered.get(i).pos());}
    BlockState want(int i){return plan.ordered.get(i).state();}
    boolean skip(BlockState state,MinecraftClient c,BlockPos p){
        return state.getBlock() instanceof FluidBlock||state.getHardness(c.world,p)<0||
            skip.contains(Registries.BLOCK.getId(state.getBlock()).toString());
    }
    void update(MinecraftClient c,int i){
        BlockPos p=pos(i);
        boolean loaded=c.world.isChunkLoaded(p)&&!c.world.isOutOfHeightLimit(p);
        unknown.set(i,!loaded);
        BlockState now=loaded?c.world.getBlockState(p):Blocks.AIR.getDefaultState();
        if(plan==null){
            boolean ignore=loaded&&!now.isAir()&&skip(now,c,p);
            ignored.set(i,ignore);
            pending.set(i,loaded&&!now.isAir()&&!ignore);
        }else{
            BlockState want=want(i),old=previous[i];
            pending.set(i,now!=want);
            if(old==now) return;
            Item item=Materials.item(want);
            if(old==null){
                Materials.add(totals,item,Materials.units(want));
                if(Materials.wet(want)) Materials.add(totals,Items.WATER_BUCKET,1);
            }else{
                Materials.add(needed,item,-Materials.need(want,old));
                if(Materials.needsWater(want,old)) Materials.add(needed,Items.WATER_BUCKET,-1);
            }
            Materials.add(needed,item,Materials.need(want,now));
            if(Materials.needsWater(want,now)) Materials.add(needed,Items.WATER_BUCKET,1);
            previous[i]=now;
            dirty=true;
        }
    }
    void tick(MinecraftClient c,long tick){
        if(tick>=nextScan){
            long until=System.nanoTime()+1800000;
            for(int j=0;j<8192;j++){
                update(c,cursor++);
                if(cursor==size){
                    cursor=0;passes++;nextScan=tick+15;break;
                }
                if((j&127)==127&&System.nanoTime()>until) break;
            }
        }
        if(plan!=null&&(dirty||tick%10==0)){
            lines=totals.entrySet().stream().map(e->new Materials.Line(e.getKey(),e.getValue(),
                    needed.getOrDefault(e.getKey(),0),Materials.count(c,e.getKey())))
                .sorted(Comparator.comparingInt(Materials.Line::missing).reversed().thenComparing(Materials.Line::id)).toList();
            dirty=false;
        }
    }
    String progress(){
        if(passes==0) return "Scanning "+cursor+" / "+size;
        int left=pending.cardinality(),unseen=unknown.cardinality();
        return (plan==null?left+" left   "+ignored.cardinality()+" skipped":(size-left)+" / "+size+" matched")+
                (unseen==0?"":"   "+unseen+" unknown");
    }
}
