package dev.quarry;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.util.*;

final class Settings {
    static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("quarry.json");
    int placeDelay=4,mineDelay=2,turnSpeed=14,timeout=60,pages=2,walkRange=12;
    boolean walk=true,restock=true,protect=true,ghost=true;
    long limit=100000;
    String skip="minecraft:bedrock,minecraft:reinforced_deepslate,minecraft:spawner";
    List<String> permittedServers=new ArrayList<>();

    static Settings load(){
        try{
            Settings s=JSON.fromJson(Files.readString(FILE),Settings.class);
            s.pages=Math.clamp(s.pages,1,10);
            s.walkRange=Math.clamp(s.walkRange,4,24);
            s.turnSpeed=Math.clamp(s.turnSpeed,2,45);
            s.timeout=Math.clamp(s.timeout,20,200);
            s.placeDelay=Math.clamp(s.placeDelay,1,40);
            s.mineDelay=Math.clamp(s.mineDelay,0,40);
            s.limit=Math.clamp(s.limit,0L,1000000000000L);
            Objects.requireNonNull(s.skip);
            Objects.requireNonNull(s.permittedServers);
            return s;
        }catch(Exception e){return new Settings();}
    }
    boolean save(){
        try{
            Path tmp=FILE.resolveSibling("quarry.json.tmp");
            Files.writeString(tmp,JSON.toJson(this));
            Files.move(tmp,FILE,StandardCopyOption.REPLACE_EXISTING);
            return true;
        }catch(Exception e){return false;}
    }
}
