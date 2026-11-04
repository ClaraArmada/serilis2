package net.github.claraworlddom.serilis.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.cubic.CubeChunkStorage;
import net.github.claraworlddom.serilis.common.world.cubic.CubeSection;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep old byte-Y saves readable; new section records retain integer Y. This does not widen BlockPos or the
 * dimension codec. Deferred blocks are only admitted after the storage bridge's data-version check. */
@Mixin(SerializableChunkData.class)
public abstract class CubeSerializationMixin {
    @ModifyVariable(method="parse",at=@At("STORE"),name="y")
    private static int serilis$readSectionY(int original,@Local(name="sectionTag") CompoundTag tag) {
        return tag.getIntOr("Y",original);
    }
    @WrapOperation(method="write",at=@At(value="INVOKE",target="Lnet/minecraft/nbt/CompoundTag;putByte(Ljava/lang/String;B)V"))
    private void serilis$writeSectionY(CompoundTag tag,String key,byte value,Operation<Void> original,
            @Local SerializableChunkData.SectionData section) {
        tag.putInt(key,section.y());
    }
    @Inject(method="parse",at=@At("RETURN"))
    private static void serilis$deferredSections(LevelHeightAccessor height,PalettedContainerFactory factory,CompoundTag tag,
            CallbackInfoReturnable<SerializableChunkData> cir) {
        var result=cir.getReturnValue(); if(result==null)return;
        var metadata=new java.util.HashMap<Integer,CompoundTag>();
        for(var section:tag.getListOrEmpty("sections").compoundStream().toList())
            if(section.contains(CubeChunkStorage.DEFERRED))metadata.put(section.getIntOr("Y",0),section.getCompoundOrEmpty(CubeChunkStorage.DEFERRED));
        for(int i=0;i<result.sectionData().size();i++) {
            var section=result.sectionData().get(i); CompoundTag ref=metadata.get(section.y());
            if(ref==null || section.chunkSection()==null)continue;
            var store=CubeChunkStorage.owner(ref);
            var cube=new CubeSection(store.residency(),section.chunkSection().getBiomes(),biomes->store.loadSection(ref,factory,biomes),null);
            cube.reuseRecord(ref);
            var palette=store.proceduralPalette(ref); if(palette!=null)cube.sourcePalette(palette);
            result.sectionData().set(i,new SerializableChunkData.SectionData(section.y(),cube,section.blockLight(),section.skyLight()));
        }
    }
    @WrapOperation(method="write",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/LevelChunkSection;getStates()Lnet/minecraft/world/level/chunk/PalettedContainer;"))
    private PalettedContainer<BlockState> serilis$reuseRecord(LevelChunkSection section,Operation<PalettedContainer<BlockState>> original) {
        if(SerilisConfig.cubicDiskStorage() && section instanceof CubeSection cube && cube.reusedRecord()!=null)
            return new PalettedContainer<>(Blocks.AIR.defaultBlockState(),Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY));
        return original.call(section);
    }
    @Inject(method="write",at=@At("RETURN"))
    private void serilis$immutableReferences(CallbackInfoReturnable<CompoundTag> cir) {
        if(!SerilisConfig.cubicDiskStorage())return;
        var records=new java.util.HashMap<Integer,CompoundTag>();
        for(var section:((SerializableChunkData)(Object)this).sectionData())
            if(section.chunkSection() instanceof CubeSection cube) {
                CompoundTag ref=cube.reusedRecord(); if(ref!=null)records.put(section.y(),ref);
            }
        for(var section:cir.getReturnValue().getListOrEmpty("sections").compoundStream().toList()) {
            CompoundTag ref=records.get(section.getIntOr("Y",0));
            if(ref!=null)section.put(CubeChunkStorage.DEFERRED,ref);
        }
    }
}
