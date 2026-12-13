package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Logs the text of every sign you load. Signs leak base names, coords, "X was here", group tags, etc.
 * Signs that look like they contain coordinates or match your keywords get highlighted in chat.
 */
public class SignLogger extends Module {
    private static final Pattern COORDS = Pattern.compile("-?\\d{3,8}[ ,/]+(-?\\d{1,3}[ ,/]+)?-?\\d{3,8}");

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> chatAll = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-all").description("Print every sign in chat (spammy near spawn).").defaultValue(false).build());

    private final Setting<Boolean> chatInteresting = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-interesting").description("Print signs with coordinates or keywords.").defaultValue(true).build());

    private final Setting<List<String>> keywords = sgGeneral.add(new StringListSetting.Builder()
        .name("keywords")
        .description("Case-insensitive words that make a sign interesting.")
        .defaultValue(List.of("base", "stash", "home", "spawn", "kit", "dupe", "trap", "here", "coords", "highway", "portal", "farm"))
        .build());

    private final Setting<Integer> minSpawnDistance = sgGeneral.add(new IntSetting.Builder()
        .name("min-distance-from-spawn").defaultValue(500).min(0).sliderMax(50000).build());

    private final Set<BlockPos> seen = new HashSet<>();

    public SignLogger() {
        super(Category.BaseHunting, "sign-logger", "Logs all sign text to signs.csv, highlights signs with coords or keywords.");
    }

    @Override
    public void onDeactivate() {
        seen.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        seen.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (mc.level == null) return;
        for (BlockEntity be : event.chunk().getBlockEntities().values()) {
            if (!(be instanceof SignBlockEntity sign)) continue;
            BlockPos pos = be.getBlockPos();
            if (Math.hypot(pos.getX(), pos.getZ()) < minSpawnDistance.get()) continue;
            if (!seen.add(pos.immutable())) continue;

            String front = join(sign.getFrontText());
            String back = join(sign.getBackText());
            String text = back.isEmpty() ? front : (front.isEmpty() ? back : front + " || " + back);
            if (text.isBlank()) continue;

            FindStore.signsLogged++;
            String dim = Dims.name(mc.level);
            FindStore.appendLine("signs.csv", "time,dimension,x,y,z,text", String.join(",",
                FindStore.now(), dim, String.valueOf(pos.getX()), String.valueOf(pos.getY()), String.valueOf(pos.getZ()), FindStore.csv(text)));

            boolean interesting = COORDS.matcher(text).find();
            if (!interesting) {
                String lower = text.toLowerCase(Locale.ROOT);
                for (String k : keywords.get()) {
                    if (!k.isBlank() && lower.contains(k.toLowerCase(Locale.ROOT))) {
                        interesting = true;
                        break;
                    }
                }
            }

            if (chatAll.get() || (interesting && chatInteresting.get())) {
                infoThrottled("Sign at (highlight)%d, %d, %d(default): \"%s\"", pos.getX(), pos.getY(), pos.getZ(), text);
            }
        }
    }

    private static String join(SignText t) {
        StringBuilder sb = new StringBuilder();
        for (Component c : t.getMessages(false)) {
            String s = c.getString().trim();
            if (s.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(" | ");
            sb.append(s);
        }
        return sb.toString();
    }

    @Override
    public String getInfoString() {
        return String.valueOf(FindStore.signsLogged);
    }
}
