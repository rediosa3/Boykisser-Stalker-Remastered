package com.thestalker.init;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, "stalker");

    public static final RegistryObject<SoundEvent> MEOW = register("meow");
    public static final RegistryObject<SoundEvent> NERD = register("nerd");
    public static final RegistryObject<SoundEvent> CHASE_LOOP = register("chase_loop");
    public static final RegistryObject<SoundEvent> HI = register("hi");
    public static final RegistryObject<SoundEvent> TAUNT = register("taunt");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("stalker", name)));
    }
}
