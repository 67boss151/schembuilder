package dev.quarry;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import java.util.*;

final class Preview {
    static final int BATCH=1024;
    private static final Direction[] SIDES={Direction.UP,Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST,null};
    private final Map<Integer,VertexBuffer> mesh=new HashMap<>();
    private final Map<Integer,BitSet> visible=new HashMap<>();
    private final Random random=Random.create();
    private Blueprint plan;
    private int cursor;
    float pitch=26,yaw=-38,zoom=1;
    void clear(){
        for(VertexBuffer v:mesh.values()) if(v!=null) v.close();
        mesh.clear();visible.clear();cursor=0;plan=null;
    }
    void reset(){pitch=26;yaw=-38;zoom=1;}
    private RenderLayer layer(){return RenderLayer.getEntityTranslucent(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);}
    private void bake(MinecraftClient c,int start,int end,BitSet mask){
        VertexBuffer old=mesh.remove(start);
        if(old!=null) old.close();
        if(mask!=null) visible.put(start,mask);else visible.remove(start);
        MatrixStack matrix=new MatrixStack();
        try(BufferAllocator allocator=new BufferAllocator(1<<18)){
            RenderLayer layer=layer();
            BufferBuilder buffer=new BufferBuilder(allocator,layer.getDrawMode(),layer.getVertexFormat());
            for(int i=start;i<end;i++){
                if(mask!=null&&!mask.get(i-start)) continue;
                var cell=plan.ordered.get(i);
                BlockPos p=cell.pos();
                BlockState state=cell.state();
                matrix.push();matrix.translate(p.getX(),p.getY(),p.getZ());
                if(state.getBlock() instanceof AbstractChestBlock<?>){
                    matrix.translate(.0625,0,.0625);matrix.scale(.875f,.875f,.875f);
                    state=Blocks.OAK_PLANKS.getDefaultState();
                }else if(state.getBlock() instanceof FluidBlock){
                    state=(state.isOf(Blocks.WATER)?Blocks.LIGHT_BLUE_STAINED_GLASS:Blocks.ORANGE_STAINED_GLASS).getDefaultState();
                }else if(state.getRenderType()!=BlockRenderType.MODEL){
                    state=Blocks.BARREL.getDefaultState();
                }
                var model=c.getBlockRenderManager().getModel(state);
                for(Direction side:SIDES){
                    if(side!=null){
                        BlockState neighbor=plan.blocks.get(p.offset(side));
                        if(neighbor!=null&&neighbor.isOpaqueFullCube()) continue;
                    }
                    random.setSeed(42);
                    for(var q:model.getQuads(state,side,random)){
                        int color=q.hasTint()?c.getBlockColors().getColor(state,null,null,q.getTintIndex()):0xffffff;
                        float shade=switch(q.getFace()){
                            case UP->1f;case DOWN->.57f;case EAST,WEST->.78f;default->.91f;
                        };
                        buffer.quad(matrix.peek(),q,shade*((color>>16)&255)/255f,shade*((color>>8)&255)/255f,
                            shade*(color&255)/255f,1f,LightmapTextureManager.MAX_LIGHT_COORDINATE,OverlayTexture.DEFAULT_UV);
                    }
                }
                matrix.pop();
            }
            BuiltBuffer data=buffer.endNullable();
            if(data!=null){
                VertexBuffer v=new VertexBuffer(GlUsage.STATIC_WRITE);
                v.bind();v.upload(data);VertexBuffer.unbind();mesh.put(start,v);
            }else mesh.put(start,null);
        }
    }

    private void draw(Survey survey,boolean ghost){
        if(plan!=survey.plan){clear();plan=survey.plan;}
        int size=plan.ordered.size();
        long deadline=System.nanoTime()+2800000;
        // Only rebuild the affected batches when a scan finds a change.
        for(int i=0;i<size&&System.nanoTime()<deadline;i+=BATCH){
            int start=cursor,end=Math.min(start+BATCH,size);
            cursor=end==size?0:end;
            BitSet mask=ghost&&survey.passes>0?survey.pending.get(start,end):null;
            if(mask!=null&&mask.cardinality()==end-start) mask=null;
            if(!mesh.containsKey(start)||!Objects.equals(mask,visible.get(start)))
                bake(MinecraftClient.getInstance(),start,end,mask);
        }
        RenderLayer layer=layer();
        for(VertexBuffer v:mesh.values()) if(v!=null) v.draw(layer);
    }
    void gui(DrawContext g,Survey survey,int x,int y,int w,int h){
        var size=survey.plan.size;
        double cs=Math.abs(Math.cos(Math.toRadians(yaw))),sn=Math.abs(Math.sin(Math.toRadians(yaw)));
        double projectedWidth=cs*size.getX()+sn*size.getZ();
        double projectedHeight=Math.cos(Math.toRadians(pitch))*size.getY()+
            Math.abs(Math.sin(Math.toRadians(pitch)))*(sn*size.getX()+cs*size.getZ());
        float scale=(float)(zoom*.91*Math.min(w/projectedWidth,h/projectedHeight));
        g.enableScissor(x,y,x+w,y+h);g.draw();
        var mv=RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try{
            mv.translate(x+w*.5f,y+h*.5f,180).scale(scale,-scale,scale)
                .rotateX((float)Math.toRadians(pitch)).rotateY((float)Math.toRadians(yaw))
                .translate(-size.getX()*.5f,-size.getY()*.5f,-size.getZ()*.5f);
            RenderSystem.setShaderColor(1.42f,1.42f,1.42f,1f);
            draw(survey,false);
        }finally{RenderSystem.setShaderColor(1,1,1,1);mv.popMatrix();g.disableScissor();}
    }
    void world(Quarry q,WorldRenderContext ctx){
        if(!q.cfg.ghost||ctx.matrixStack()==null||ctx.consumers()==null||q.c.currentScreen instanceof Panel) return;
        Vec3d eye=ctx.camera().getPos();
        boolean building=q.engine.job!=null?q.engine.job.plan!=null:q.tab!=1;
        Box box;
        if(building&&q.build!=null){
            BlockPos p=q.origin;
            box=new Box(Vec3d.of(p),Vec3d.of(p.add(q.build.plan.size)));
            var mv=RenderSystem.getModelViewStack();
            mv.pushMatrix();
            try{
                mv.mul(ctx.matrixStack().peek().getPositionMatrix())
                    .translate((float)(p.getX()-eye.x),(float)(p.getY()-eye.y),(float)(p.getZ()-eye.z));
                RenderSystem.setShaderColor(.56f,.92f,1f,.42f);
                draw(q.build,true);
            }finally{RenderSystem.setShaderColor(1,1,1,1);mv.popMatrix();}
        }else if(!building&&q.dig!=null){
            box=new Box(Vec3d.of(q.dig.area.low()),Vec3d.of(q.dig.area.high().add(1,1,1)));
        }else if(!building&&(q.a!=null||q.b!=null)){
            box=new Box(q.a!=null?q.a:q.b);
        }else return;
        Box local=box.offset(eye.negate()).expand(.003);
        VertexRendering.drawBox(ctx.matrixStack(),ctx.consumers().getBuffer(RenderLayer.getLines()),
            local,building?.19f:1,building?.92f:.63f,building?1:.27f,.95f);
        if(!building) VertexRendering.drawFilledBox(ctx.matrixStack(),ctx.consumers().getBuffer(RenderLayer.getDebugFilledBox()),
            local.minX,local.minY,local.minZ,local.maxX,local.maxY,local.maxZ,1,.56f,.2f,.15f);
    }
}
