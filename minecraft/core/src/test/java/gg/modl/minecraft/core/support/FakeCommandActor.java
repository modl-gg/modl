package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakeCommandActor implements CommandActor, CommandOriginActor, ChatTextActor {
    private final CommandOrigin origin;
    private final String name;
    private final List<String> messages = new CopyOnWriteArrayList<>();
    private final List<String> errors = new CopyOnWriteArrayList<>();
    private final List<ChatText> texts = new CopyOnWriteArrayList<>();

    public FakeCommandActor(UUID uuid, String name) {
        this(CommandOrigin.player(uuid), name);
    }

    public FakeCommandActor(CommandOrigin origin, String name) {
        this.origin = origin;
        this.name = name;
    }

    public static FakeCommandActor console() {
        return new FakeCommandActor(CommandOrigin.serverConsole(), "CONSOLE");
    }

    @Override
    public CommandOrigin origin() {
        return origin;
    }

    public List<String> messages() {
        return messages;
    }

    public String lastMessage() {
        return messages.isEmpty() ? null : messages.get(messages.size() - 1);
    }

    public List<String> errors() {
        return errors;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public UUID uniqueId() {
        return origin.actorId();
    }

    @Override
    public void reply(String message) {
        messages.add(message);
    }

    @Override
    public void reply(ChatText text) {
        texts.add(text);
        messages.add(text.legacyText());
    }

    public List<ChatText> texts() {
        return texts;
    }

    @Override
    public void sendRawMessage(String message) {
        messages.add(message);
    }

    @Override
    public void sendRawError(String message) {
        errors.add(message);
    }

    @Override
    public Lamp<?> lamp() {
        return null;
    }
}
