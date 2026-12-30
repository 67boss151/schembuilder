package dev.quarry;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.item.*;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import java.util.*;

// A storage link is scoped to the current world and must be explicitly selected.
final class Depot {
    private final MinecraftClient c;
    private final Settings cfg;
    private final Set<Item> protectedItems=new HashSet<>();
    BlockPos link;
    private Item wanted;
    private Navigator nav;
    private int age,stable,wait,transfer,menu=-1;
    boolean active;
    Depot(MinecraftClient client,Settings cfg){c=client;this.cfg=cfg;}

    boolean valid(BlockPos p){
        if(p==null||!c.world.isChunkLoaded(p)) return false;
        var state=c.world.getBlockState(p);
        return state.isOf(Blocks.CHEST)||state.isOf(Blocks.BARREL);
    }
    void snapshot(){
        protectedItems.clear();
        for(int i=0;i<36;i++) protectedItems.add(c.player.getInventory().getStack(i).getItem());
    }
    void begin(Item material){
        wanted=material;active=true;nav=null;age=stable=wait=transfer=0;menu=-1;
    }
    void cancel(){
        if(!active)return;
        active=false;
        if(nav!=null){c.options.forwardKey.setPressed(false);c.options.jumpKey.setPressed(false);}
        if(c.player!=null&&c.currentScreen instanceof GenericContainerScreen&&
                c.player.currentScreenHandler.syncId==menu&&c.player.currentScreenHandler.getCursorStack().isEmpty())
            c.player.closeHandledScreen();
    }
    // null means keep working. An empty string indicates a confirmed transfer.
    String tick(){
        if(++age>500||!valid(link))return "Storage inaccessible";
        if(wait>0){
            if(++wait>cfg.timeout+20)return "Storage timed out";
            if(c.currentScreen==null)return null;
            if(!(c.currentScreen instanceof GenericContainerScreen)||
               !(c.player.currentScreenHandler instanceof GenericContainerScreenHandler screen)||
               !screen.getCursorStack().isEmpty())return "Storage interrupted";
            if(menu<0)menu=screen.syncId;
            if(screen.syncId!=menu)return "Storage changed";
            if(transfer>0){
                if(++transfer<5)return null;
                if(wanted==null?c.player.getInventory().getEmptySlot()>=0:Materials.count(c,wanted)>0)return "";
                if(transfer>cfg.timeout)return "Storage transfer failed";
                return null;
            }
            if(wait<8||screen.getRevision()<1&&wait<cfg.timeout/2)return null;
            int slots=screen.getRows()*9;
            int first=wanted==null?slots:0,last=wanted==null?slots+27:slots;
            for(int i=first;i<last;i++){
                ItemStack stack=screen.getSlot(i).getStack();
                if(stack.isEmpty()||!stack.getComponentChanges().isEmpty()) continue;
                if(wanted!=null?!stack.isOf(wanted):
                    (protectedItems.contains(stack.getItem())||stack.getMaxCount()<=1)) continue;
                c.interactionManager.clickSlot(menu,i,0,SlotActionType.QUICK_MOVE,c.player);
                transfer=1;return null;
            }
            return wanted==null?"Clear a slot manually":"Storage lacks "+wanted.getName().getString();
        }
        if(c.currentScreen!=null||c.player.currentScreenHandler!=c.player.playerScreenHandler||
                c.options.attackKey.isPressed()||c.options.useKey.isPressed())return "Storage interrupted";
        if(nav!=null){
            c.options.forwardKey.setPressed(false);c.options.jumpKey.setPressed(false);
            switch(nav.tick(c,link,null,cfg)){
                case FAILED -> {return "No path to storage";}
                case ARRIVED -> nav=null;
                default -> {}
            }
            return null;
        }
        Aim aim=Aim.find(c,link,null,c.player.getEyePos());
        if(aim==null){
            if(!cfg.walk)return "Move closer to storage";
            nav=new Navigator(c.player.getBlockPos());return null;
        }
        if(!Aim.turn(c,aim.hit().getPos().subtract(c.player.getEyePos()),cfg.turnSpeed,true)){stable=0;return null;}
        if(++stable<2||!(c.crosshairTarget instanceof BlockHitResult hit)||!Aim.sameFace(hit,link,aim.hit().getSide()))return null;
        if(!c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit).isAccepted())return "Cannot open storage";
        c.player.swingHand(Hand.MAIN_HAND);wait=1;return null;
    }
}
