package br.com.petrick.fornalhastech.block;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import br.com.petrick.fornalhastech.registry.ModBlockEntities;
import br.com.petrick.fornalhastech.registry.ModParticles;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.jspecify.annotations.Nullable;
public class TechFurnaceBlock extends BaseEntityBlock {
 public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
 public static final BooleanProperty LIT=BlockStateProperties.LIT;
 public static final BooleanProperty CORE=BooleanProperty.create("core");
 public static final BooleanProperty COOKING=BooleanProperty.create("cooking");
 public static final IntegerProperty MODE=IntegerProperty.create("mode",0,2);
 public static final IntegerProperty VISUAL_COLOR=IntegerProperty.create("visual_color",0,6);
 public static final float CASING_INSET = 0.75F;
 public static final float CORNER_INSET = 0.40625F;
 public static final float CORNER_SIZE = 3.54375F;
 public static final MapCodec<TechFurnaceBlock> CODEC = simpleCodec(TechFurnaceBlock::new);
 @Override protected MapCodec<TechFurnaceBlock> codec() { return CODEC; }

 private static final VoxelShape CASING_SHAPE = createCasingShape();

 private static VoxelShape createCasingShape() {
  double inset = CASING_INSET, limit = 16 - inset;
  VoxelShape shape = box(inset, inset, inset, limit, limit, limit);
  double far = 16 - CORNER_INSET - CORNER_SIZE;
  double[] corners = {CORNER_INSET, far};
  for (double x : corners) {
   for (double y : corners) {
    for (double z : corners) {
     shape = Shapes.or(shape, box(x, y, z, x + CORNER_SIZE, y + CORNER_SIZE, z + CORNER_SIZE));
    }
   }
  }
  return shape;
 }

 @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
  return state.getValue(MODE) == 0 ? CASING_SHAPE : super.getShape(state, level, pos, context);
 }

 @Override public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
  // Keep existing attachments supported when loading a world with the new casing.
  return Shapes.block();
 }
 public TechFurnaceBlock(Properties p){super(p);registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(LIT,false).setValue(CORE,false).setValue(COOKING,false).setValue(MODE,0).setValue(VISUAL_COLOR,0));}
 @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){b.add(FACING,LIT,CORE,COOKING,MODE,VISUAL_COLOR);}
 @Nullable @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
 @Override public RenderShape getRenderShape(BlockState s){return RenderShape.MODEL;}
 public static int getTechnologyColor(int color) {
  return switch (color) {
   case 1 -> 0xFFE83E3E;
   case 2 -> 0xFFE8EFF1;
   case 3 -> 0xFFFFC844;
   case 4 -> 0xFF43D878;
   case 5 -> 0xFF42D8ED;
   case 6 -> 0xFFAD704A;
   default -> 0xFF000000;
  };
 }
 @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
  if (state.getValue(MODE) == 0 && state.getValue(LIT)) spawnVanillaFurnaceParticles(state, level, pos, random);
  if (state.getValue(VISUAL_COLOR) == 0 || !state.getValue(COOKING) || random.nextFloat() >= 0.7875F) return;
  int color = getTechnologyColor(state.getValue(VISUAL_COLOR));
  DustParticleOptions particle = new DustParticleOptions(color, 0.55F);
  double x = pos.getX() + 0.28 + random.nextDouble() * 0.44;
  double y = pos.getY() + 0.96 + random.nextDouble() * 0.12;
  double z = pos.getZ() + 0.28 + random.nextDouble() * 0.44;
  level.addParticle(particle, x, y, z,
      (random.nextDouble() - 0.5) * 0.008, 0.012 + random.nextDouble() * 0.015,
      (random.nextDouble() - 0.5) * 0.008);
 }
 private static void spawnVanillaFurnaceParticles(BlockState state, Level level, BlockPos pos, RandomSource random) {
  Direction facing = state.getValue(FACING);
  double centerX = pos.getX() + 0.5D;
  double centerY = pos.getY();
  double centerZ = pos.getZ() + 0.5D;
  double inset = CASING_INSET / 16.0D;
  double span = 1 - 2 * inset;
  double across = (random.nextDouble() * 0.6D - 0.3D) * span;
  double front = 0.52D - inset;
  double frontX = facing.getAxis() == Direction.Axis.X ? facing.getStepX() * front : across;
  double frontZ = facing.getAxis() == Direction.Axis.Z ? facing.getStepZ() * front : across;
  double y = centerY + inset + random.nextDouble() * 6.0D / 16.0D * span;
  level.addParticle(ModParticles.TECH_FLAME.get(), centerX + frontX, y, centerZ + frontZ, 0.0D, 0.0D, 0.0D);
 }
 @Override public boolean isSignalSource(BlockState state) { return true; }
 @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
  return state.getValue(COOKING) ? 15 : 0;
 }
 @Override public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
  return state.getValue(COOKING) ? 15 : 0;
 }
 @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }
 @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
  BlockEntity blockEntity = level.getBlockEntity(pos);
  return blockEntity instanceof Container container
      ? AbstractContainerMenu.getRedstoneSignalFromContainer(container) : 0;
 }
 @Nullable @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new TechFurnaceEntity(p,s);}
 @Nullable @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){return level.isClientSide()?null:createTickerHelper(type,ModBlockEntities.TECH_FURNACE.get(),TechFurnaceEntity::tick);}

 @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
         Player player, InteractionHand hand, BlockHitResult hit) {
  return interact(stack, level, pos, player);
 }

 @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
         Player player, BlockHitResult hit) {
  return interact(ItemStack.EMPTY, level, pos, player);
 }

 private InteractionResult interact(ItemStack held, Level level, BlockPos pos, Player player) {
  if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof TechFurnaceEntity furnace) {
   if (player.isShiftKeyDown()) {
    if (furnace.installModule(held)) return InteractionResult.CONSUME;
    if (held.isEmpty()) {
     ItemStack removed = furnace.removeModule();
     if (!removed.isEmpty()) {
      if (!player.getInventory().add(removed)) popResource(level, pos, removed);
      return InteractionResult.CONSUME;
     }
    }
   }
   serverPlayer.openMenu(furnace);
   return InteractionResult.CONSUME;
  }
  return InteractionResult.SUCCESS;
 }
}
