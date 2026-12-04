package gg.modl.minecraft.paper.features.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;

public class ModlServerCommand {
    private final FeaturesReloadPresenter presenter;

    public ModlServerCommand(FeaturesReloadPresenter presenter) {
        this.presenter = presenter;
    }

    public LiteralCommandNode<CommandSourceStack> create() {
        return Commands.literal("modlserver")
                .requires(commandSourceStack -> commandSourceStack.getSender().hasPermission("modl.server.reload"))
                .executes(ctx -> {
                    ctx.getSource().getSender().sendRichMessage(presenter.usage());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            presenter.reload(mes -> ctx.getSource().getSender().sendRichMessage(mes));
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }
}
