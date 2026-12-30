package dev.quarry;

import net.minecraft.block.*;
import net.minecraft.block.enums.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import java.util.*;

final class Materials {
    record Line(Item item,int total,int remaining,int held) {
        int missing(){return Math.max(0,remaining-held);}
        String id(){return Registries.ITEM.getId(item).toString();}
    }
    static boolean secondary(BlockState s){
        return s.getOrEmpty(Properties.DOUBLE_BLOCK_HALF).orElse(null)==DoubleBlockHalf.UPPER ||
                s.getOrEmpty(Properties.BED_PART).orElse(null)==BedPart.HEAD;
    }
    static boolean wet(BlockState s){return s.getOrEmpty(Properties.WATERLOGGED).orElse(false);}
    static int units(BlockState s){
        if(secondary(s)) return 0;
        if(s.getOrEmpty(Properties.SLAB_TYPE).orElse(null)==SlabType.DOUBLE) return 2;
        if(s.isOf(Blocks.SNOW)) return s.get(Properties.LAYERS);
        if(s.contains(Properties.CANDLES)) return s.get(Properties.CANDLES);
        if(s.isOf(Blocks.SEA_PICKLE)) return s.get(Properties.PICKLES);
        if(s.isOf(Blocks.TURTLE_EGG)) return s.get(Properties.EGGS);
        if(s.getBlock() instanceof FluidBlock&&s.getFluidState().isStill()==false) return 0;
        return 1;
    }
    static Item item(BlockState s){
        if(s.isOf(Blocks.WATER)) return Items.WATER_BUCKET;
        if(s.isOf(Blocks.LAVA)) return Items.LAVA_BUCKET;
        if(s.isOf(Blocks.REDSTONE_WIRE)) return Items.REDSTONE;
        if(s.isOf(Blocks.TRIPWIRE)) return Items.STRING;
        return s.getBlock().asItem();
    }
    static int need(BlockState want,BlockState actual){
        if(actual==want) return 0;
        int n=units(want);
        if(actual.isOf(want.getBlock())) return Math.max(0,n-units(actual));
        return n;
    }
    static boolean needsWater(BlockState want,BlockState actual){
        return wet(want)&&!wet(actual)&&!actual.isOf(Blocks.WATER);
    }
    static void add(Map<Item,Integer> counts,Item item,int number){
        if(number==0||item==Items.AIR) return;
        counts.merge(item,number,Integer::sum);
    }
    static int count(MinecraftClient c,Item item){
        int n=0;
        for(int i=0;i<36;i++){
            ItemStack stack=c.player.getInventory().getStack(i);
            if(stack.isOf(item)) n+=stack.getCount();
        }
        return n;
    }
    static int find(MinecraftClient c,Item item,boolean restock){
        var inv=c.player.getInventory();
        if(inv.getStack(inv.selectedSlot).isOf(item)) return inv.selectedSlot;
        for(int i=0;i<(restock?36:9);i++) if(inv.getStack(i).isOf(item)) return i;
        return -1;
    }
    static int tool(MinecraftClient c,BlockState s,Settings cfg){
        var inv=c.player.getInventory();
        float best=-1;
        int choice=-1;
        for(int j=0;j<(cfg.restock?36:9);j++){
            int i=(inv.selectedSlot+j)%(cfg.restock?36:9);
            ItemStack stack=inv.getStack(i);
            if(s.isToolRequired()&&!stack.isSuitableFor(s)) continue;
            if(cfg.protect&&stack.isDamageable()&&stack.getMaxDamage()-stack.getDamage()<=2) continue;
            float speed=stack.getMiningSpeedMultiplier(s);
            if(speed>best){best=speed;choice=i;}
        }
        return choice;
    }
    static boolean equip(MinecraftClient c,int slot){
        var player=c.player;
        var inv=player.getInventory();
        if(slot==inv.selectedSlot) return true;
        if(slot<9) inv.setSelectedSlot(slot);
        else c.interactionManager.clickSlot(player.playerScreenHandler.syncId,slot,inv.selectedSlot,SlotActionType.SWAP,player);
        return false;
    }
}

