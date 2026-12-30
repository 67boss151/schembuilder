package dev.quarry;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.*;
import net.minecraft.block.enums.*;
import net.minecraft.nbt.*;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.*;
import java.util.*;
import java.nio.file.*;
import java.math.BigDecimal;

public final class Checks {
    static void check(boolean valid,String message){
        if(!valid) throw new AssertionError(message);
    }
    static NbtCompound xyz(int x,int y,int z){
        var c=new NbtCompound();c.putInt("x",x);c.putInt("y",y);c.putInt("z",z);return c;
    }
    static NbtCompound state(String name,String... properties){
        var c=new NbtCompound();c.putString("Name","minecraft:"+name);
        var p=new NbtCompound();
        for(int i=0;i<properties.length;i+=2) p.putString(properties[i],properties[i+1]);
        c.put("Properties",p);return c;
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.createGameVersion();Bootstrap.initialize();
        check(Engine.eligible("localhost:25565","fabric"),"private server");
        check(!Engine.eligible("play.DonutSMP.net","fabric"),"restricted host");
        check(!Engine.eligible("example.org","DonutSMP"),"restricted brand");
        check(!Engine.eligible("","fabric"),"missing server");
        var dir=Files.createTempDirectory("quarry-tests");
        for(int bits=2;bits<=16;bits++){
            Random random=new Random(bits);
            int[] n=random.ints(333,0,1<<bits).toArray();
            long[] data=new long[(bits*n.length+63)/64];
            for(int i=0;i<n.length;i++)for(int j=0;j<bits;j++){
                int k=i*bits+j;
                if((n[i]&(1<<j))!=0) data[k/64]|=1L<<(k%64);
            }
            for(int i=0;i<n.length;i++)check(n[i]==Blueprint.index(data,bits,i),"packed value");
        }
        var palette=new NbtList();
        palette.add(state("air"));palette.add(state("oak_stairs","facing","east","waterlogged","true"));
        palette.add(state("oak_slab","type","double"));
        var region=new NbtCompound();
        region.put("BlockStatePalette",palette);
        region.put("Size",xyz(-3,2,-2));region.put("Position",xyz(4,2,1));
        region.putLongArray("BlockStates",new long[]{1L|(2L<<22)});
        var regions=new NbtCompound();regions.put("A",region);
        var more=region.copy();more.put("Position",xyz(10,2,1));regions.put("B",more);
        var root=new NbtCompound();root.put("Regions",regions);
        var file=dir.resolve("packed.litematic");NbtIo.writeCompressed(root,file);
        var bp=Blueprint.load(file);
        check(bp.size.equals(new BlockPos(9,2,2))&&bp.ordered.size()==4,"region bounds");
        var stair=bp.blocks.get(BlockPos.ORIGIN);
        check(Materials.wet(stair)&&stair.get(Properties.HORIZONTAL_FACING)==Direction.EAST,"stairs");
        check(bp.turn().blocks.get(new BlockPos(1,0,0)).get(Properties.HORIZONTAL_FACING)==Direction.SOUTH,"orientation");
        check(bp.turn().turn().turn().turn().blocks.equals(bp.blocks),"rotation round trip");
        var slab=bp.blocks.get(new BlockPos(2,1,1));
        check(Materials.units(slab)==2&&Materials.need(slab,Blocks.OAK_SLAB.getDefaultState())==1,"slab count");
        check(Materials.need(stair,stair)==0&&!Materials.needsWater(stair,stair),"existing state");
        check(!Aim.compatible(stair,stair.with(Properties.HORIZONTAL_FACING,Direction.WEST)),"wrong facing");
        region.putLongArray("BlockStates",new long[0]);
        try{Blueprint.parse("bad",root);throw new AssertionError("truncation");}catch(IllegalArgumentException expected){}
        for(int k=0;k<Area.ORDERS.length;k++){
            var area=Area.of(new BlockPos(4,2,1),new BlockPos(-3,0,-1),k);
            Set<BlockPos> visited=new HashSet<>();
            for(int i=0;i<area.volume();i++){
                var p=area.at(i);visited.add(p);
                check(p.getX()>=-3&&p.getX()<=4&&p.getY()>=0&&p.getY()<=2&&Math.abs(p.getZ())<=1,"within bounds");
            }
            check(visited.size()==72,"unique area");
            check(area.at(0).getY()==(k<4?2:0),"direction");
            for(BlockPos end:List.of(new BlockPos(2,0,0),new BlockPos(0,0,2),new BlockPos(0,2,0))){
                var narrow=Area.of(BlockPos.ORIGIN,end,k);
                var points=new HashSet<BlockPos>();
                for(int j=0;j<narrow.volume();j++){
                    check(narrow.contains(narrow.at(j)),"narrow area containment");
                    points.add(narrow.at(j));
                }
                check(points.size()==3&&points.contains(end),"narrow area endpoints");
            }
        }
        var offers=Market.parse("""
            {"status":200,"result":[
              {"item":{"id":"STONE","count":1},"price":7,"seller":{"name":"A"}},
              {"item":{"id":"minecraft:stone","count":16},"price":80,"seller":{"name":"B"}},
              {"item":{"id":"minecraft:redstone","count":16},"price":1,"seller":{"name":"C"}},
              {"item":{"id":"stone","count":5},"price":1,"time_left":0,"seller":{"name":"D"}}]}
            ""","minecraft:stone");
        check(offers.size()==2&&offers.getFirst().seller().equals("B"),"exact match and price per item");
        check(Market.recommend(offers,1,BigDecimal.valueOf(100))==1,"avoid overbuying");
        check(Market.recommend(offers,15,BigDecimal.valueOf(100))==0,"cover shortage");
        check(Market.recommend(offers,15,BigDecimal.valueOf(10))==1,"affordable partial lot");
        check(Market.recommend(offers,15,BigDecimal.ONE)==-1,"no affordable lots");
        var ledger=dir.resolve("receipts.json");
        var market=new Market(ledger);
        market.record(offers.getFirst(),79);
        check(market.history.isEmpty(),"limit");
        market.record(offers.getFirst(),80);
        check(new Market(ledger).spent().equals(new BigDecimal("80")),"receipt persistence");
        Files.delete(file);Files.delete(ledger);Files.delete(dir);
        System.out.println("Passed packed data, signed regions, state rotation, material counts, areas, offers and ledger checks.");
    }
}
