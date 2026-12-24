package br.com.petrick.fornalhastech.registry;

import br.com.petrick.fornalhastech.FornalhasTech;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Furnace-local particle type used to render vanilla flame at reduced scale. */
public final class ModParticles {
    public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, FornalhasTech.MODID);
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> TECH_FLAME =
            TYPES.register("tech_flame", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
