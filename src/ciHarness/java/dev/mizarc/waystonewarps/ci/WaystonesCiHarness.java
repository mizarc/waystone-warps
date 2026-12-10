package dev.mizarc.waystonewarps.ci;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * CI only. Registers the console command "wwci run (scenario|all)" and loads the Kotlin scenarios through a class loader
 * whose parent is the Waystones plugin's own loader, so the scenarios see Waystones' real classes and its real Koin
 * (a loader of this plugin would see an empty Koin). Java on purpose: this shell needs no Kotlin library of its own.
 */
public final class WaystonesCiHarness extends JavaPlugin {
    private static final String ENTRY = "dev.mizarc.waystonewarps.ci.scenarios.Runner";
    private static final String SCENARIOS = "dev.mizarc.waystonewarps.ci.scenarios.";
    private boolean started;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender)) {
            sender.sendMessage("wwci is console only");
            return true;
        }
        if (args.length != 2 || !args[0].equals("run")) {
            sender.sendMessage("usage: wwci run <scenario|all>");
            return true;
        }
        if (started) {
            getLogger().info("CI-HARNESS FAIL setup: wwci run was sent twice");
            return true;
        }
        started = true;
        try {
            Plugin waystones = getServer().getPluginManager().getPlugin("Waystones");
            if (waystones == null || !waystones.isEnabled()) throw new IllegalStateException("the Waystones plugin is not enabled");
            URLClassLoader loader = new ScenarioLoader(new URL[]{getFile().toURI().toURL()}, waystones.getClass().getClassLoader());
            Runnable runner = (Runnable) loader.loadClass(ENTRY).getConstructor(Plugin.class, String.class).newInstance(this, args[1]);
            runner.run();   // returns at once, the scenarios run on their own thread
        } catch (Throwable t) {
            getLogger().info("CI-HARNESS FAIL setup: " + t);
            getLogger().info("CI-HARNESS DONE pass=0 fail=1");
        }
        return true;
    }

    /**
     * Child-first for the scenario classes. Legacy plugin loaders see each other's classes, so a normal parent-first
     * lookup could return the copy that THIS plugin's loader holds (which cannot see Koin) instead of ours.
     */
    private static final class ScenarioLoader extends URLClassLoader {
        ScenarioLoader(URL[] urls, ClassLoader parent) {
            super("ww-ci-scenarios", urls, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith(SCENARIOS)) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) c = findClass(name);
                if (resolve) resolveClass(c);
                return c;
            }
        }
    }
}
