package com.gradientnick.musiczone.client.command;

import com.gradientnick.musiczone.client.ZoneMusicClient;
import com.gradientnick.musiczone.client.pack.ZonePack;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * 공백 전까지의 아무 문자(한글 포함)를 이름으로 읽는다. 바닐라 string()은 한글을 따옴표 없이 못 읽는다.
 * 띄어쓰기가 있는 이름은 "..."로 감싸면 된다.
 *
 * {@link Kind#ZONE}은 현재 팩에 있는 구역 이름만 통과시킨다(없으면 파싱 실패 → 다른 분기로 넘어감).
 */
public final class NameArgumentType implements ArgumentType<String> {
    private static final SimpleCommandExceptionType EMPTY =
            new SimpleCommandExceptionType(Text.translatable("musiczone.arg.name_empty"));
    private static final SimpleCommandExceptionType NO_ZONE =
            new SimpleCommandExceptionType(Text.translatable("musiczone.arg.no_such_zone"));

    public enum Kind { ANY, PACK, ZONE }

    private final Kind kind;

    private NameArgumentType(Kind kind) {
        this.kind = kind;
    }

    public static NameArgumentType name() {
        return new NameArgumentType(Kind.ANY);
    }

    public static NameArgumentType pack() {
        return new NameArgumentType(Kind.PACK);
    }

    public static NameArgumentType zone() {
        return new NameArgumentType(Kind.ZONE);
    }

    public static String get(CommandContext<?> ctx, String argName) {
        return ctx.getArgument(argName, String.class);
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        String value;
        if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
            value = reader.readQuotedString();
        } else {
            int start = reader.getCursor();
            while (reader.canRead() && reader.peek() != ' ') reader.skip();
            value = reader.getString().substring(start, reader.getCursor());
        }
        if (value.isBlank()) throw EMPTY.createWithContext(reader);
        if (kind == Kind.ZONE) {
            ZoneMusicClient mod = ZoneMusicClient.get();
            ZonePack pack = mod != null ? mod.activePack() : null;
            if (pack == null || pack.findZone(value) == null) throw NO_ZONE.createWithContext(reader);
        }
        return value;
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        ZoneMusicClient mod = ZoneMusicClient.get();
        if (mod == null) return Suggestions.empty();
        Stream<String> names = switch (kind) {
            case PACK -> mod.packs().all().stream().map(p -> p.name);
            case ZONE -> {
                ZonePack pack = mod.activePack();
                yield pack == null ? Stream.empty() : pack.zones.stream().map(z -> z.name);
            }
            default -> Stream.empty();
        };
        return CommandSource.suggestMatching(names.map(NameArgumentType::quoteIfSpaces), builder);
    }

    static String quoteIfSpaces(String s) {
        return s.indexOf(' ') >= 0 ? "\"" + s.replace("\"", "\\\"") + "\"" : s;
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("room", "\"my room\"");
    }
}
