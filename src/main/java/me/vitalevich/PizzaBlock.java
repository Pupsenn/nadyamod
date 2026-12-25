package me.vitalevich;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A placeable pizza, consumed in eight portions. The state survives save/reload. */
public final class PizzaBlock extends Block {
    public static final IntegerProperty BITES = IntegerProperty.create("bites", 0, 7);
    private static final int[] TOTAL = {14,16,18,20,20,20};
    private final int kind;
    PizzaBlock(BlockBehaviour.Properties properties, int kind) {
        super(properties);
        this.kind=kind;
        registerDefaultState(stateDefinition.any().setValue(BITES,0));
    }
    public static int portion(int kind,int bite) {
        if(kind<0||kind>=TOTAL.length||bite<0||bite>=8)throw new IllegalArgumentException("Invalid pizza portion");
        int total=TOTAL[kind];
        return total*(bite+1)/8-total*bite/8;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(BITES);
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){
        return Block.box(1+state.getValue(BITES)*1.75,0,1,15,2,15);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(player.isSpectator()||!player.canEat(false)||!level.mayInteract(player,pos))return InteractionResult.PASS;
        if(!level.isClientSide()){
            int bite=state.getValue(BITES);
            player.getFoodData().eat(portion(kind,bite),.3f);
            if(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)Core.sound(serverPlayer,"pizza.bite");
            if(bite==7)level.removeBlock(pos,false);
            else level.setBlockAndUpdate(pos,state.setValue(BITES,bite+1));
        }
        return InteractionResult.SUCCESS;
    }
}
