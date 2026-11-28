package com.gradientnick.musiczone.client.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * 블록 좌표 한 축. 바닐라처럼 {@code 12}, {@code -3.5}(내림), {@code ~}, {@code ~5}, {@code ~-2} 를 받는다.
 * 바닐라 {@code BlockPosArgumentType}은 절대 좌표 변환에 {@code ServerCommandSource}가 필요해 클라이언트 명령에 못 쓴다.
 */
public final class CoordArgumentType implements ArgumentType<CoordArgumentType.Coord> {
    private static final SimpleCommandExceptionType EMPTY =
            new SimpleCommandExceptionType(Text.translatable("musiczone.arg.coord_empty"));
    private static final SimpleCommandExceptionType BAD =
            new SimpleCommandExceptionType(Text.translatable("musiczone.arg.coord_invalid"));

    /** 상대 좌표면 {@code relative}가 true이고 {@code value}는 기준점에 더할 값. */
    public record Coord(boolean relative, double value) {
        public int resolve(double base) {
            return MathHelper.floor(relative ? base + value : value);
        }
    }

    public enum Axis { X, Y, Z }

    private final Axis axis;

    private CoordArgumentType(Axis axis) {
        this.axis = axis;
    }

    public static CoordArgumentType coord(Axis axis) {
        return new CoordArgumentType(axis);
    }

    public static Coord get(CommandContext<?> ctx, String argName) {
        return ctx.getArgument(argName, Coord.class);
    }

    @Override
    public Coord parse(StringReader reader) throws CommandSyntaxException {
        if (!reader.canRead()) throw EMPTY.createWithContext(reader);
        boolean relative = false;
        if (reader.peek() == '~') {
            relative = true;
            reader.skip();
            if (!reader.canRead() || reader.peek() == ' ') return new Coord(true, 0);
        }
        int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') reader.skip();
        String raw = reader.getString().substring(start, reader.getCursor());
        try {
            return new Coord(relative, Double.parseDouble(raw));
        } catch (NumberFormatException e) {
            reader.setCursor(start);
            throw BAD.createWithContext(reader);
        }
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        Stream<String> options = Stream.of("~");
        if (context.getSource() instanceof FabricClientCommandSource src && src.getPlayer() != null) {
            var pos = src.getPlayer().getBlockPos();
            int cur = switch (axis) {
                case X -> pos.getX();
                case Y -> pos.getY();
                case Z -> pos.getZ();
            };
            options = Stream.of(String.valueOf(cur), "~");
        }
        return CommandSource.suggestMatching(options, builder);
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("10", "~", "~-3");
    }
}
