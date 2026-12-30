package dev.quarry;

import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.resource.*;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

public final class Quarry implements ClientModInitializer {
    static Quarry instance;
    final Path folder=FabricLoader.getInstance().getGameDir().resolve("schematics");
    final Settings cfg=Settings.load();
    final Market market=new Market();
    final Preview preview=new Preview();
    MinecraftClient c;
    Engine engine;
    ClientWorld world;
    BlockPos a,b,origin;
    Survey build,dig;
    int order,tab,request;
    long ticks;
    boolean loading;
    KeyBinding panel,pause,stop,first,last;
    static KeyBinding key(String name,int code){
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.quarry."+name,code,"category.quarry"));
    }
    public static boolean holdAttack(){return instance!=null&&instance.engine!=null&&instance.engine.attackHeld();}
    @Override public void onInitializeClient(){
        instance=this;
        c=MinecraftClient.getInstance();engine=new Engine(c,cfg);
        panel=key("panel",GLFW.GLFW_KEY_K);
        pause=key("pause",GLFW.GLFW_KEY_P);
        stop=key("stop",GLFW.GLFW_KEY_END);
        first=key("a",GLFW.GLFW_KEY_LEFT_BRACKET);
        last=key("b",GLFW.GLFW_KEY_RIGHT_BRACKET);
        try{Files.createDirectories(folder);}catch(Exception e){engine.status="Cannot create schematics folder";}
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(ctx->preview.world(this,ctx));
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener(){
            public Identifier getFabricId(){return Identifier.of("quarry","mesh");}
            public void reload(ResourceManager mgr){c.execute(preview::clear);}
        });
    }
    void tick(MinecraftClient client){
        ticks++;
        if(c.world!=world){
            engine.stop("Ready");world=c.world;build=dig=null;origin=a=b=null;
            engine.depot.link=null;
            preview.clear();request++;loading=false;
            if(market.busy) market.cancel();
        }
        if(world==null||c.player==null||c.interactionManager==null) return;
        while(stop.wasPressed()) engine.stop("Stopped");
        while(pause.wasPressed()) engine.toggle();
        while(first.wasPressed()) corner(true);
        while(last.wasPressed()) corner(false);
        while(panel.wasPressed()&&c.currentScreen==null) c.setScreen(new Panel(this));
        if(build!=null) build.tick(c,ticks);
        if(dig!=null) dig.tick(c,ticks);
        engine.tick();
        if(engine.job!=null&&ticks%10==0) c.player.sendMessage(Text.literal("Quarry   "+engine.status+"   /   "+engine.job.progress()),true);
    }
    BlockPos target(boolean adjacent){
        if(c.crosshairTarget instanceof BlockHitResult h&&h.getType()==HitResult.Type.BLOCK)
            return adjacent?h.getBlockPos().offset(h.getSide()):h.getBlockPos();
        return c.player.getBlockPos();
    }
    boolean editable(){
        if(engine.job!=null){engine.status="Stop the job before editing";return false;}
        if(loading){engine.status="Loading schematic";return false;}
        return true;
    }
    void corner(boolean first){
        if(!editable()) return;
        tab=1;
        if(first) a=target(false);else b=target(false);
        area();
        c.player.sendMessage(Text.literal((first?"A  ":"B  ")+(first?a:b).toShortString()),true);
    }
    void area(){
        dig=null;
        if(a==null||b==null){engine.status="Select the other corner";return;}
        Area box=Area.of(a,b,order);
        if(box.volume()<1){engine.status="Area too large (1M max)";return;}
        dig=new Survey(null,null,box,cfg);
        engine.status="Area selected";
    }
    void load(Supplier<Blueprint> work,BlockPos at){
        if(!editable()) return;
        loading=true;int version=++request;
        engine.status="Reading schematic";
        CompletableFuture.supplyAsync(work).whenComplete((bp,error)->c.execute(()->{
            if(version!=request) return;
            loading=false;
            if(error!=null){
                Throwable cause=error.getCause()==null?error:error.getCause();
                engine.status="Load failed  "+cause.getMessage();return;
            }
            preview.clear();
            origin=at;build=new Survey(bp,origin,null,cfg);engine.status="Plan loaded";
        }));
    }
    void file(Path file){
        load(()->{
            try{return Blueprint.load(file);}
            catch(Exception e){throw new CompletionException(e);}
        },target(true));
    }
    void move(BlockPos at){
        if(build==null||!editable()) return;
        origin=at;build=new Survey(build.plan,at,null,cfg);engine.status="Plan moved";
    }
    void save(){if(!cfg.save()) engine.status="Cannot save settings";}
}
