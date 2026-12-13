package com.sinthoras.hydroenergy.server.commands;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;

import com.sinthoras.hydroenergy.HE;
import com.sinthoras.hydroenergy.server.HEServer;

/**
 * Sets the water spread limits of a dam from the position of the player. Usable in survival by the owner of the dam
 * and by operators.
 *
 * /helimit <ID> ecke1 | ecke2 | oben | unten | zeigen (English aliases: corner1, corner2, up, down, show)
 */
public class HECommandLimit extends CommandBase {

    // First corner per player and dam, until the second corner is set
    private static final Map<String, int[]> firstCorners = new HashMap<>();

    @Override
    public String getCommandName() {
        return "helimit";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("hegrenze");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/helimit <ID> <ecke1|ecke2|oben|unten|zeigen>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        // Fine grained check (owner or operator) happens in processCommand
        return sender instanceof EntityPlayerMP;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] params) {
        if (params.length == 2) {
            return getListOfStringsMatchingLastWord(params, "ecke1", "ecke2", "oben", "unten", "zeigen");
        }
        return null;
    }

    private static void say(ICommandSender sender, String message) {
        sender.addChatMessage(new ChatComponentText(message));
    }

    private static boolean isOperator(EntityPlayerMP player) {
        final MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return false;
        }
        if (server.isSinglePlayer()) {
            return true;
        }
        return server.getConfigurationManager().func_152596_g(player.getGameProfile());
    }

    @Override
    public void processCommand(ICommandSender sender, String[] params) {
        if (!(sender instanceof EntityPlayerMP)) {
            say(sender, "Dieser Befehl geht nur als Spieler im Spiel.");
            return;
        }
        final EntityPlayerMP player = (EntityPlayerMP) sender;
        if (params.length != 2) {
            say(sender, "Benutzung: " + getCommandUsage(sender));
            return;
        }

        final int waterId;
        try {
            waterId = Integer.parseInt(params[0]);
        } catch (NumberFormatException e) {
            say(sender, "\"" + params[0] + "\" ist keine Damm-ID. Die IDs zeigt /helistcontrollers.");
            return;
        }
        if (!HEServer.instance.isValidPlacedDam(waterId)) {
            say(sender, "Es gibt keinen Damm mit ID " + waterId + ". Die IDs zeigt /helistcontrollers.");
            return;
        }
        final String owner = HEServer.instance.getOwnerName(waterId);
        if (!player.getCommandSenderName().equalsIgnoreCase(owner) && !isOperator(player)) {
            say(sender, "Nur der Besitzer des Damms (" + owner + ") oder ein Operator darf die Grenzen setzen.");
            return;
        }
        if (player.dimension != HEServer.instance.getDimensionId(waterId)) {
            say(sender, "Du bist nicht in der Dimension dieses Damms.");
            return;
        }

        final int x = MathHelper.floor_double(player.posX);
        final int y = MathHelper.floor_double(player.posY);
        final int z = MathHelper.floor_double(player.posZ);

        int west = HEServer.instance.getWaterLimitWest(waterId);
        int down = HEServer.instance.getWaterLimitDown(waterId);
        int north = HEServer.instance.getWaterLimitNorth(waterId);
        int east = HEServer.instance.getWaterLimitEast(waterId);
        int up = HEServer.instance.getWaterLimitUp(waterId);
        int south = HEServer.instance.getWaterLimitSouth(waterId);

        final String key = player.getCommandSenderName() + "#" + waterId;
        final String action = params[1].toLowerCase();
        switch (action) {
            case "ecke1":
            case "corner1":
                firstCorners.put(key, new int[] { x, z });
                say(
                        sender,
                        "Ecke 1 gesetzt bei X " + x
                                + " Z "
                                + z
                                + ". Jetzt zur gegenüberliegenden Ecke gehen und /helimit "
                                + waterId
                                + " ecke2 eingeben.");
                return;
            case "ecke2":
            case "corner2": {
                final int[] first = firstCorners.remove(key);
                if (first == null) {
                    say(sender, "Erst Ecke 1 setzen: /helimit " + waterId + " ecke1");
                    return;
                }
                west = Math.min(first[0], x);
                east = Math.max(first[0], x);
                north = Math.min(first[1], z);
                south = Math.max(first[1], z);
                break;
            }
            case "oben":
            case "up":
                up = y;
                break;
            case "unten":
            case "down":
                down = y;
                break;
            case "zeigen":
            case "show":
                sayLimits(sender, waterId);
                return;
            default:
                say(sender, "Unbekannte Angabe \"" + params[1] + "\". " + getCommandUsage(sender));
                return;
        }

        HEServer.instance.onConfigRequest(
                waterId,
                HEServer.instance.getMode(waterId),
                west,
                down,
                north,
                east,
                up,
                south);
        HE.info(player.getCommandSenderName() + " changed the limits of dam " + waterId + " via /helimit " + action);
        say(sender, "Grenzen von Damm " + waterId + " geändert.");
        sayLimits(sender, waterId);
    }

    private static void sayLimits(ICommandSender sender, int waterId) {
        say(
                sender,
                "Damm " + waterId
                        + ": X "
                        + HEServer.instance.getWaterLimitWest(waterId)
                        + " bis "
                        + HEServer.instance.getWaterLimitEast(waterId)
                        + ", Z "
                        + HEServer.instance.getWaterLimitNorth(waterId)
                        + " bis "
                        + HEServer.instance.getWaterLimitSouth(waterId)
                        + ", Y "
                        + HEServer.instance.getWaterLimitDown(waterId)
                        + " bis "
                        + HEServer.instance.getWaterLimitUp(waterId)
                        + " (Steuerung auf Y "
                        + HEServer.instance.getControllerY(waterId)
                        + ")");
    }
}
