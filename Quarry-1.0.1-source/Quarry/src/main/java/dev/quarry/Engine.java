package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.util.*;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.*;
import java.util.*;

final class Engine {
    private final MinecraftClient c;
    private final Settings cfg;
    Survey job;
    boolean paused;
    String status="Ready";
    private int index=-1,search,delay,waiting,age,stable,retries,verify=-1;
    private int pathCandidate=-1;
    private Navigator nav;
    private Aim mining;
    private BlockState before;
    private boolean moving,sneaking;
    final Depot depot;
    private Item shortage;
    private int resumeSearch;
    private String obstacle="No reachable target";
    Engine(MinecraftClient client,Settings settings){c=client;cfg=settings;depot=new Depot(c,cfg);}

    static boolean eligible(String address,String brand){
        return !address.isBlank()&&!address.toLowerCase(Locale.ROOT).contains("donutsmp")
            &&!brand.toLowerCase(Locale.ROOT).contains("donutsmp");
    }
    String operatorServer(){
        var entry=c.getCurrentServerEntry();
        if(c.isInSingleplayer()||entry==null||c.player==null||!c.player.hasPermissionLevel(2)) return null;
        String address=entry.address.toLowerCase(Locale.ROOT);
        return eligible(address,String.valueOf(c.getNetworkHandler().getBrand()))?address:null;
    }
    void toggleOperatorServer(){
        String address=operatorServer();
        if(address==null||job!=null) return;
        boolean enable=!cfg.permittedServers.contains(address);
        var previous=new ArrayList<>(cfg.permittedServers);
        if(enable) cfg.permittedServers.add(address);
        else cfg.permittedServers.removeIf(address::equals);
        if(!cfg.save()){cfg.permittedServers=previous;status="Cannot save server settings";return;}
        status=(enable?"Automation enabled on ":"Guide only on ")+address;
    }
    boolean allowed(){
        if(c.isInSingleplayer()) return true;
        var entry=c.getCurrentServerEntry();
        if(entry==null||c.player==null) return false;
        String address=entry.address.toLowerCase(Locale.ROOT);
        String brand=String.valueOf(c.getNetworkHandler().getBrand()).toLowerCase(Locale.ROOT);
        return eligible(address,brand)&&cfg.permittedServers.contains(address);
    }
    void start(Survey survey){
        if(job!=null){status="Stop the current job first";return;}
        if(!allowed()){status="Guide only on this server";return;}
        if(survey==null){status="Select a plan or both corners first";return;}
        if(survey.area!=null&&depot.link!=null&&survey.area.contains(depot.link)){
            status="Move storage outside the dig";return;
        }
        depot.snapshot();job=survey;paused=false;reset();delay=2;status="Starting";
    }
    void toggle(){
        if(job==null){status="No active job";return;}
        if(!paused){pause("Paused");return;}
        if(!allowed()){stop("Guide only on this server");return;}
        reset();paused=false;status="Resuming";
    }
    void pause(String why){release();paused=true;status=why;}
    void stop(String why){release();paused=false;job=null;status=why;}
    private void release(){
        depot.cancel();
        if(moving){c.options.forwardKey.setPressed(false);c.options.jumpKey.setPressed(false);moving=false;}
        if(sneaking){c.options.sneakKey.setPressed(false);sneaking=false;}
        if(mining!=null&&c.interactionManager!=null&&c.player!=null) c.interactionManager.cancelBlockBreaking();
        mining=null;
    }
    private void reset(){
        release();index=pathCandidate=verify=-1;search=age=stable=waiting=retries=0;shortage=null;nav=null;
        obstacle="No reachable target";
    }
    private void defer(String reason){
        release();obstacle=reason;age=stable=waiting=0;nav=null;index=-1;retries=0;
    }
    private BlockState desired(int i){return job.plan==null?null:job.want(i);}
    private Item item(BlockState want,BlockState actual){
        if(Materials.needsWater(want,actual)&&want.isOf(actual.getBlock())) return Items.WATER_BUCKET;
        return Materials.item(want);
    }

    private void choose(){
        if(job.pending.isEmpty()){
            if(!job.unknown.isEmpty()){pause("Unloaded or out-of-height cells");return;}
            if(verify<0){verify=job.passes+1;job.nextScan=0;job.cursor=0;status="Verifying world";return;}
            if(job.passes>=verify) stop("Complete");
            return;
        }
        verify=-1;
        long end=System.nanoTime()+1800000;
        for(int n=0;n<192&&System.nanoTime()<end;n++){
            int i=job.pending.nextSetBit(search);
            if(i<0){
                if(pathCandidate>=0&&cfg.walk){
                    index=pathCandidate;nav=new Navigator(c.player.getBlockPos());
                    resumeSearch=index+1;pathCandidate=-1;status="Finding a path";return;
                }
                if(shortage!=null&&cfg.restock&&depot.link!=null){
                    if(c.player.getInventory().getEmptySlot()<0){pause("Make space for materials");return;}
                    depot.begin(shortage);status="Restocking "+shortage.getName().getString();return;
                }
                pause(obstacle);return;
            }
            search=i+1;
            job.update(c,i);
            if(!job.pending.get(i)){if(job.pending.isEmpty()) search=0;return;}
            if(job.unknown.get(i)){obstacle="Unloaded cells";continue;}
            BlockPos p=job.pos(i);
            BlockState want=desired(i),now=c.world.getBlockState(p);
            if(want!=null){
                if(Materials.secondary(want)||Materials.need(want,now)==0&&!Materials.needsWater(want,now)){
                    obstacle="Check state at "+p.toShortString();continue;
                }
                if(!now.isReplaceable()&&!now.isOf(want.getBlock())){
                    obstacle="Occupied at "+p.toShortString();continue;
                }
                Item required=item(want,now);
                if(required==Items.AIR||required==Items.LAVA_BUCKET){
                    obstacle="Manual placement at "+p.toShortString();continue;
                }
                if(Materials.find(c,required,cfg.restock)<0){
                    if(shortage==null)shortage=required;
                    obstacle="Need "+required.getName().getString();continue;
                }
            }
            if(Aim.find(c,p,want,c.player.getEyePos())!=null){index=i;return;}
            obstacle="Need support or access "+p.toShortString();
            if(pathCandidate<0&&cfg.walk&&p.isWithinDistance(c.player.getBlockPos(),cfg.walkRange+4)){
                pathCandidate=i;
                if(job.plan==null) search=job.size;
            }
            if(pathCandidate>=0&&i-pathCandidate>32) search=job.size;
        }
    }

    // Only the normal held-attack branch of MinecraftClient is enabled.
    boolean attackHeld(){
        if(mining==null||job==null||paused||c.currentScreen!=null||c.world==null||c.player==null||
                !c.player.isAlive()||c.player.isUsingItem()||!allowed()) return false;
        if(job.area==null||!job.area.contains(mining.target())||!(c.crosshairTarget instanceof BlockHitResult bh)
                ||!Aim.sameFace(bh,mining.target(),mining.hit().getSide())) return false;
        return c.world.getBlockState(mining.target())==before&&c.player.getEyePos().isInRange(bh.getPos(),c.player.getBlockInteractionRange());
    }

    void tick(){
        if(job==null||paused) return;
        if(!allowed()||c.player.isSpectator()||!c.player.isAlive()){stop("Unavailable");return;}
        if(depot.active){
            String result=depot.tick();
            if(result!=null){
                if(result.isEmpty()){reset();delay=5;status="Inventory updated";}
                else pause(result);
            }
            return;
        }
        if(c.currentScreen!=null||c.player.currentScreenHandler!=c.player.playerScreenHandler||
                !c.player.currentScreenHandler.getCursorStack().isEmpty()||c.player.isUsingItem()||
                c.options.attackKey.isPressed()||c.options.useKey.isPressed()){
            pause("Paused for player input");return;
        }
        if(moving){c.options.forwardKey.setPressed(false);c.options.jumpKey.setPressed(false);moving=false;}
        if(job.passes==0) return;
        if(delay>0){delay--;return;}
        if(index<0){choose();return;}
        BlockPos pos=job.pos(index);
        BlockState now=c.world.getBlockState(pos),want=desired(index);
        if(waiting>0){
            if(++waiting<settle()) return;
            if(now!=before){
                job.update(c,index);reset();delay=cfg.placeDelay-1;return;
            }
            if(waiting>cfg.timeout){
                if(++retries>=2){pause("No confirmation "+pos.toShortString());return;}
                waiting=stable=age=0;
            }
            return;
        }
        job.update(c,index);
        if(job.unknown.get(index)){pause("Target unloaded");return;}
        if(want==null&&!job.area.contains(pos)){pause("Outside mining bounds");return;}
        if(!job.pending.get(index)){
            reset();delay=want==null?cfg.mineDelay:cfg.placeDelay;return;
        }
        if(want==null&&!c.player.isCreative()&&c.player.getInventory().getEmptySlot()<0){
            if(depot.link!=null){reset();depot.begin(null);status="Unloading new stacks";return;}
            pause("Inventory full. Clear a slot");return;
        }
        if(nav!=null){
            moving=true;
            switch(nav.tick(c,pos,want,cfg)){
                case FAILED -> {defer("No safe route "+pos.toShortString());search=resumeSearch;}
                case ARRIVED -> {nav=null;search=resumeSearch;delay=3;}
                case MOVING -> status="Walking";
                case SEARCHING -> status="Finding a path";
            }
            return;
        }
        if(++age>1200){pause("Taking too long "+pos.toShortString());return;}
        if(mining!=null){
            if(now!=before){reset();delay=cfg.mineDelay;return;}
            if(attackHeld()) return;
            release();stable=0;
        }
        if(!c.player.isOnGround()&&!c.player.getAbilities().flying){status="Waiting for footing";return;}
        int slot=want==null?(c.player.isCreative()?c.player.getInventory().selectedSlot:Materials.tool(c,now,cfg)):
            Materials.find(c,item(want,now),cfg.restock);
        if(slot<0){pause(want==null?"Need a suitable tool":"Missing material");return;}
        if(!Materials.equip(c,slot)){delay=2;stable=0;status="Equipping";return;}
        Aim aim=Aim.find(c,pos,want,c.player.getEyePos());
        if(aim==null){defer("Blocked "+pos.toShortString());return;}
        BlockHitResult hit=aim.hit();
        if(want!=null&&!sneaking&&c.world.getBlockState(hit.getBlockPos()).hasBlockEntity()&&
                !(want.getBlock() instanceof ChestBlock)){
            sneaking=true;c.options.sneakKey.setPressed(true);delay=4;return;
        }
        status="Aiming "+pos.toShortString();
        if(!Aim.turn(c,hit.getPos().subtract(c.player.getEyePos()),cfg.turnSpeed,true)){stable=0;return;}
        if(++stable<2) return;
        if(!(c.crosshairTarget instanceof BlockHitResult live)||!Aim.sameFace(live,hit.getBlockPos(),hit.getSide())||
            !live.getPos().isInRange(hit.getPos(),.14)){
            if(stable>14) defer("Obstructed "+pos.toShortString());
            return;
        }
        before=now;
        if(want==null){
            mining=aim;status="Mining "+pos.toShortString();return;
        }
        if(!c.player.getMainHandStack().isOf(aim.item())||!aim.predict(c,live,c.player.getEyePos(),true)){
            defer("Check orientation "+pos.toShortString());return;
        }
        ActionResult result=aim.item()==Items.WATER_BUCKET?
            c.interactionManager.interactItem(c.player,Hand.MAIN_HAND):
            c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,live);
        if(!result.isAccepted()){defer("Placement refused "+pos.toShortString());return;}
        c.player.swingHand(Hand.MAIN_HAND);waiting=1;status="Confirming "+pos.toShortString();
    }
    private int settle(){
        var e=c.getNetworkHandler().getPlayerListEntry(c.player.getUuid());
        return c.isInSingleplayer()?2:Math.clamp(3+(e==null?3:e.getLatency()/50),3,cfg.timeout-1);
    }
}

