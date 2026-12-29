package dev.anhuar.handler;

import dev.anhuar.SizeChange;
import dev.anhuar.command.SizeCommand;

public class CommandHandler {

    public CommandHandler(SizeChange plugin) {
        new SizeCommand(plugin).register();
    }
}
