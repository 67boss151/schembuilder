package dev.quarry;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;

// Use Fabric's development loader to apply the same registry access rules as runClient.
public final class TestLauncher {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        Knot knot=new Knot(EnvType.CLIENT);
        knot.init(new String[0]);
        knot.loadIntoTarget("dev.quarry.Checks").getMethod("main",String[].class).invoke(null,(Object)args);
    }
}
