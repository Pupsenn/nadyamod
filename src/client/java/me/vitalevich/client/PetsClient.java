package me.vitalevich.client;

import me.vitalevich.Pets;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.CatRenderer;
import net.minecraft.client.renderer.entity.CowRenderer;

public final class PetsClient {
    public static void init() {
        EntityRendererRegistry.register(Pets.ELISEY, CowRenderer::new);
        EntityRendererRegistry.register(Pets.PUFF, CatRenderer::new);
        me.vitalevich.client.geo.GeoRuntime.init();
    }
}
