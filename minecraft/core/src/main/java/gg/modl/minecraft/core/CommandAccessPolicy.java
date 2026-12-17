package gg.modl.minecraft.core;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.staff.action.StaffActionDenied;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.text.ChatText;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.list.AnnotationList;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.exception.SendableException;

@RequiredArgsConstructor
public final class CommandAccessPolicy {
    private final StaffActionGate gate;

    public void requireRunning() {
        try {
            gate.requireRunning();
        } catch (StaffActionDenied denied) {
            throw deny(denied.reason());
        }
    }

    public <A extends CommandActor> void install(Lamp.Builder<A> builder) {
        builder.commandCondition(context -> enforce(context.command().annotations(), context.actor()));
        builder.parameterTypes(types -> types.addContextParameter(AuthorizedStaff.class,
                (parameter, context) -> authorize(context.command().annotations(), context.actor())));
    }

    public void enforce(AnnotationList annotations, CommandActor actor) {
        authorize(annotations, actor);
    }

    public boolean permits(AnnotationList annotations, CommandActor actor) {
        return gate.allows(StaffActors.of(actor), StaffRequirement.fromAnnotations(annotations));
    }

    AuthorizedStaff authorize(AnnotationList annotations, CommandActor actor) {
        try {
            return gate.require(StaffActors.of(actor), StaffRequirement.fromAnnotations(annotations));
        } catch (StaffActionDenied denied) {
            if (actor instanceof NetworkConsoleActor) throw refuse((NetworkConsoleActor) actor, denied.reason());
            throw deny(denied.reason());
        }
    }

    private static SendableException refuse(NetworkConsoleActor actor, ChatText message) {
        actor.run().refuse();
        return new SendableException(message.plainText()) {
            @Override
            public void sendTo(CommandActor ignored) {
            }
        };
    }

    static SendableException deny(ChatText message) {
        return new SendableException(message.plainText()) {
            @Override
            public void sendTo(CommandActor actor) {
                ChatTextActor.reply(actor, message);
            }
        };
    }
}
