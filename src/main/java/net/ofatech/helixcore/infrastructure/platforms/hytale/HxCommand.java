package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.arguments.system.OptionalArg;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.CommandScreen;
import net.ofatech.helixcore.application.hud.CommandText;
import net.ofatech.helixcore.application.hud.Droppable;
import net.ofatech.helixcore.application.hud.LateAnswer;

/** A player-only chat command with text arguments that answers with one line. */
public final class HxCommand extends AbstractCommand {

    private final List<RequiredArg<String>> arguments = new ArrayList<>();
    private final List<OptionalArg<String>> options = new ArrayList<>();
    private final BiFunction<PlayerId, List<String>, String> handler;
    private final String description;
    private final String permission;
    private final List<String> argumentNames;
    private final List<String> optionNames;
    private Executor elsewhere = Runnable::run;
    private BiFunction<PlayerId, Supplier<String>, Supplier<String>> gate;

    /**
     * @param name the command, without {@code /}
     * @param description shown in the command list
     * @param permission the node needed to run it, or {@code null} for everyone
     * @param argumentNames the required text arguments, in order
     * @param handler answers for the player who ran the command, given the argument values
     */
    public HxCommand(
            String name,
            String description,
            String permission,
            List<String> argumentNames,
            BiFunction<PlayerId, List<String>, String> handler) {
        this(name, description, permission, argumentNames, List.of(), handler);
    }

    /**
     * @param optionNames text options written {@code --name=value}. Their values come after the arguments, in order,
     *     empty when they were left out
     */
    @SuppressWarnings("this-escape")
    public HxCommand(
            String name,
            String description,
            String permission,
            List<String> argumentNames,
            List<String> optionNames,
            BiFunction<PlayerId, List<String>, String> handler) {
        super(name, description);
        this.handler = handler;
        this.description = description;
        this.permission = permission;
        this.argumentNames = List.copyOf(argumentNames);
        this.optionNames = List.copyOf(optionNames);
        for (String argument : argumentNames) {
            arguments.add(withRequiredArg(argument, argument, ArgTypes.STRING));
        }
        for (String option : optionNames) {
            options.add(withOptionalArg(option, option, ArgTypes.STRING));
        }
        if (permission == null) {
            requireNoPermission();
        } else {
            requirePermission(permission);
        }
    }

    /** The same command for the Actions tab: it must be asked for after {@link #gated}. */
    public CommandScreen.Command screen() {
        return new CommandScreen.Command(getName(), description, permission, argumentNames, optionNames, handler, gate);
    }

    /** Wraps each run on the thread the command was typed on, such as to refuse one while another runs. */
    public HxCommand gated(BiFunction<PlayerId, Supplier<String>, Supplier<String>> gate) {
        this.gate = gate;
        return this;
    }

    /** For a command that saves a file or waits for a world: it runs, and answers, on {@code executor}. */
    public HxCommand on(Executor executor) {
        this.elsewhere = executor;
        return this;
    }

    @Override
    protected CompletableFuture<Void> execute(@Nonnull CommandContext context) {
        if (!context.isPlayer()) {
            context.sendMessage(Message.raw("Only players can run this command."));
        } else {
            List<String> values = new ArrayList<>();
            arguments.forEach(argument -> values.add(CommandText.unquoted(context.get(argument))));
            options.forEach(
                    option -> values.add(context.provided(option) ? CommandText.unquoted(context.get(option)) : ""));
            PlayerId player = PlayerId.of(context.sender().getUuid());
            Supplier<String> work = () -> handler.apply(player, values);
            Supplier<String> run = gate == null ? work : gate.apply(player, work);
            Runnable answer = () -> LateAnswer.say(
                    run,
                    said -> context.sendMessage(Message.raw(said)),
                    () -> HytalePlayers.words(player, PRESS_FAILED),
                    broken -> logged(broken));
            try {
                elsewhere.execute(answer);
            } catch (Throwable refused) {
                Droppable.drop(run);
                failed(context, player, refused);
            }
        }
        return CompletableFuture.completedFuture(null);
    }

    private void failed(CommandContext context, PlayerId player, Throwable broken) {
        logged(broken);
        context.sendMessage(Message.raw(HytalePlayers.words(player, PRESS_FAILED)));
    }

    private void logged(Throwable broken) {
        HytaleLogger.forEnclosingClass().at(Level.SEVERE).withCause(broken).log("/%s failed", getName());
    }

    static final Text PRESS_FAILED = Text.key(
            "helixcore.refusal.press_failed",
            "That failed. Part of it may have happened, so check before you try again.");
}
