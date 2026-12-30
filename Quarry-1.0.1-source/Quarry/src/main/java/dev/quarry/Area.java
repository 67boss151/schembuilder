package dev.quarry;

import net.minecraft.util.math.BlockPos;

record Area(BlockPos low, BlockPos high, int order) {
    static final String[] ORDERS={"Down / +X","Down / -X","Down / +Z","Down / -Z","Up / +X","Up / -X"};
    static Area of(BlockPos a,BlockPos b,int order){
        return new Area(new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ())),
            new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ())),order);
    }
    BlockPos size(){return high.subtract(low).add(1,1,1);}
    int volume(){
        BlockPos d=size();
        if(d.getX()>1000000||d.getY()>1000000||d.getZ()>1000000) return -1;
        long n=(long)d.getX()*d.getY()*d.getZ();
        return n>1000000?-1:(int)n;
    }
    boolean contains(BlockPos p){
        return p.getX()>=low.getX()&&p.getX()<=high.getX()&&p.getY()>=low.getY()&&
            p.getY()<=high.getY()&&p.getZ()>=low.getZ()&&p.getZ()<=high.getZ();
    }
    BlockPos at(int i){
        BlockPos d=size();
        boolean swap=order==2||order==3;
        int width=swap?d.getX():d.getZ(),depth=swap?d.getZ():d.getX();
        int layer=i/(width*depth),row=i/width%depth,col=i%width;
        if((order&1)!=0) row=depth-1-row;
        if((row&1)!=0) col=width-1-col;
        return low.add(swap?col:row,order>=4?layer:d.getY()-1-layer,swap?row:col);
    }
}
