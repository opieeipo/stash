// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import io.github.opieeipo.stash.cli.commands.BackupCommand;
import io.github.opieeipo.stash.cli.commands.ChangePassphraseCommand;
import io.github.opieeipo.stash.cli.commands.CredCommand;
import io.github.opieeipo.stash.cli.commands.EnvCommand;
import io.github.opieeipo.stash.cli.commands.ExportCommand;
import io.github.opieeipo.stash.cli.commands.FileCommand;
import io.github.opieeipo.stash.cli.commands.GenCommand;
import io.github.opieeipo.stash.cli.commands.GetCommand;
import io.github.opieeipo.stash.cli.commands.InitCommand;
import io.github.opieeipo.stash.cli.commands.ListCommand;
import io.github.opieeipo.stash.cli.commands.NoteCommand;
import io.github.opieeipo.stash.cli.commands.RestoreCommand;
import io.github.opieeipo.stash.cli.commands.RunCommand;
import io.github.opieeipo.stash.cli.commands.SetCommand;
import io.github.opieeipo.stash.cli.commands.SshCommand;
import io.github.opieeipo.stash.cli.commands.StatusCommand;
import io.github.opieeipo.stash.cli.commands.UnsetCommand;
import picocli.AutoComplete;
import picocli.CommandLine;
import picocli.CommandLine.Command;

@Command(
        name = "stash",
        mixinStandardHelpOptions = true,
        version = "stash 0.2.0",
        description = "Local-first encrypted manager for development environments: "
                + "env vars, credentials, notes, files, and SSH keys per environment.",
        subcommands = {
            InitCommand.class,
            StatusCommand.class,
            EnvCommand.class,
            SetCommand.class,
            GetCommand.class,
            UnsetCommand.class,
            ListCommand.class,
            CredCommand.class,
            NoteCommand.class,
            SshCommand.class,
            FileCommand.class,
            GenCommand.class,
            ExportCommand.class,
            RunCommand.class,
            ChangePassphraseCommand.class,
            BackupCommand.class,
            RestoreCommand.class,
            AutoComplete.GenerateCompletion.class
        })
public final class StashCli implements Runnable {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    public static void main(String[] args) {
        System.exit(newCommandLine().execute(args));
    }

    /** Shared factory so tests run with the exact production configuration. */
    public static CommandLine newCommandLine() {
        return new CommandLine(new StashCli());
    }
}
