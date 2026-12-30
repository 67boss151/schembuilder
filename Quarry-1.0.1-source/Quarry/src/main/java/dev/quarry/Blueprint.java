package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

final class Blueprint {
    record Cell(BlockPos pos, BlockState state) {}
    final String name;
    final BlockPos size;
    final Map<BlockPos,BlockState> blocks;
    final List<Cell> ordered;
    final int rotation;

    private Blueprint(String name, BlockPos size, Map<BlockPos,BlockState> blocks, int rotation) {
        this.name=name;
        this.size=size;
        this.blocks=blocks;
        this.rotation=rotation;
        ordered=blocks.entrySet().stream().map(e->new Cell(e.getKey(),e.getValue()))
                .sorted(Comparator.comparingInt((Cell c)->c.pos.getY())
                        .thenComparingInt(c->priority(c.state))
                        .thenComparingInt(c->c.pos.getZ())
                        .thenComparingInt(c->(c.pos.getZ()&1)==0?c.pos.getX():-c.pos.getX())).toList();
    }

    private static int priority(BlockState s) {
        if(s.getBlock() instanceof FluidBlock) return 3;
        if(s.getBlock() instanceof FallingBlock) return 2;
        return s.isOpaqueFullCube()?0:1;
    }

    Blueprint turn(){
        Map<BlockPos,BlockState> next=new HashMap<>();
        blocks.forEach((p,s)->next.put(new BlockPos(size.getZ()-1-p.getZ(),p.getY(),p.getX()),
                s.rotate(BlockRotation.CLOCKWISE_90)));
        return new Blueprint(name,new BlockPos(size.getZ(),size.getY(),size.getX()),next,(rotation+90)%360);
    }

    static Blueprint load(Path path) throws IOException {
        return parse(path.getFileName().toString(),NbtIo.readCompressed(path,NbtSizeTracker.of(96L<<20)));
    }

    static Blueprint parse(String name,NbtCompound root) {
        NbtCompound regions=root.getCompound("Regions");
        Map<BlockPos,BlockState> raw=new HashMap<>();
        int[] lo={Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE};
        int[] hi={Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE};
        long volume=0;
        for(String region:new TreeSet<>(regions.getKeys())) {
            NbtCompound r=regions.getCompound(region);
            NbtCompound size=r.getCompound("Size"),pos=r.getCompound("Position");
            int[] d=new int[3],base=new int[3];
            for(int j=0;j<3;j++){
                String key="xyz".substring(j,j+1);
                int n=size.getInt(key),a=pos.getInt(key);
                if(n==0||Math.abs((long)n)>32768||Math.abs((long)a)>1000000||!pos.contains(key))
                    throw new IllegalArgumentException("Invalid region bounds");
                d[j]=Math.abs(n);
                base[j]=a+(n<0?n+1:0);
                lo[j]=Math.min(lo[j],base[j]);
                hi[j]=Math.max(hi[j],base[j]+d[j]);
            }
            long count=(long)d[0]*d[1]*d[2];
            if((volume+=count)>16000000) throw new IllegalArgumentException("Over 16M cells");
            NbtList list=r.getList("BlockStatePalette",NbtElement.COMPOUND_TYPE);
            if(list.isEmpty()||list.size()>65536) throw new IllegalArgumentException("Invalid palette");
            BlockState[] palette=new BlockState[list.size()];
            for(int i=0;i<list.size();i++) palette[i]=decode(list.getCompound(i));
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(list.size()-1));
            long[] data=r.getLongArray("BlockStates");
            if(data.length<(count*bits+63)/64) throw new IllegalArgumentException("Truncated block data");
            for(int i=0;i<count;i++){
                int id=index(data,bits,i);
                if(id>=palette.length) throw new IllegalArgumentException("Unknown palette index");
                BlockState state=palette[id];
                if(state.isAir()||state.isOf(Blocks.STRUCTURE_VOID)) continue;
                BlockPos p=new BlockPos(base[0]+i%d[0],base[1]+i/d[0]/d[2],base[2]+i/d[0]%d[2]);
                BlockState previous=raw.put(p,state);
                if(previous!=null&&previous!=state) throw new IllegalArgumentException("Conflicting overlapping regions");
                if(raw.size()>500000) throw new IllegalArgumentException("Over 500k solid cells");
            }
        }
        if(raw.isEmpty()) throw new IllegalArgumentException("No non-air blocks");
        Map<BlockPos,BlockState> normalized=new HashMap<>();
        raw.forEach((p,s)->normalized.put(p.add(-lo[0],-lo[1],-lo[2]),s));
        return new Blueprint(name,new BlockPos(hi[0]-lo[0],hi[1]-lo[1],hi[2]-lo[2]),normalized,0);
    }

    static int index(long[] data,int bits,int i){
        int bit=i*bits,offset=bit&63,word=bit>>>6;
        long value=data[word]>>>offset;
        if(offset+bits>64) value|=data[word+1]<<(64-offset);
        return (int)(value&((1L<<bits)-1));
    }

    private static BlockState decode(NbtCompound n){
        String name=n.getString("Name");
        Identifier id=Identifier.tryParse(name);
        if(id==null||!Registries.BLOCK.containsId(id)) throw new IllegalArgumentException("Unknown block "+name);
        BlockState s=Registries.BLOCK.get(id).getDefaultState();
        NbtCompound props=n.getCompound("Properties");
        for(String key:props.getKeys()){
            Property<?> prop=s.getBlock().getStateManager().getProperty(key);
            if(prop==null) throw new IllegalArgumentException("Unknown "+name+" property "+key);
            s=apply(s,prop,props.getString(key));
        }
        return s;
    }

    private static <T extends Comparable<T>> BlockState apply(BlockState s,Property<T> p,String value){
        return s.with(p,p.parse(value).orElseThrow(()->new IllegalArgumentException("Invalid "+p.getName()+"="+value)));
    }
}
