package com.sinthoras.hydroenergy.server.commands;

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
import com.sinthoras.hydroenergy.server.HEDam;
import com.sinthoras.hydroenergy.server.HEServer;

/**
 * Sets the water spread limits of a dam from the position of the player. Usable in survival by the owner of the dam
 * and by operators.
 *
 * /helimit <ID> corner1 | corner2 | up | down | show
 */
public class HECommandLimit extends CommandBase {

    // First corner per player and dam, until the second corner is set
    private static final Map<String, int[]> firstCorners = new HashMap<>();

    @Override
    public String getCommandName() {
        return "helimit";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/helimit <ID> <corner1|corner2|up|down|show>";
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
            return getListOfStringsMatchingLastWord(params, "corner1", "corner2", "up", "down", "show");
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
            say(sender, "This command can only be used by a player.");
            return;
        }
        final EntityPlayerMP player = (EntityPlayerMP) sender;
        if (params.length != 2) {
            say(sender, "Usage: " + getCommandUsage(sender));
            return;
        }

        final int waterId;
        try {
            waterId = Integer.parseInt(params[0]);
        } catch (NumberFormatException e) {
            say(sender, "\"" + params[0] + "\" is not a dam ID. Use /helistcontrollers to see all IDs.");
            return;
        }
        if (!HEServer.instance.isValidPlacedDam(waterId)) {
            say(sender, "There is no dam with ID " + waterId + ". Use /helistcontrollers to see all IDs.");
            return;
        }
        final String owner = HEServer.instance.getOwnerName(waterId);
        if (!player.getCommandSenderName().equalsIgnoreCase(owner) && !isOperator(player)) {
            say(sender, "Only the owner of this dam (" + owner + ") or an operator may change its limits.");
            return;
        }
        if (player.dimension != HEServer.instance.getDimensionId(waterId)) {
            say(sender, "You are not in the dimension of this dam.");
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
            case "corner1":
                firstCorners.put(key, new int[] { x, z });
                say(
                        sender,
                        "Corner 1 set at X " + x
                                + " Z "
                                + z
                                + ". Now go to the opposite corner and use /helimit "
                                + waterId
                                + " corner2");
                return;
            case "corner2": {
                final int[] first = firstCorners.remove(key);
                if (first == null) {
                    say(sender, "Set corner 1 first: /helimit " + waterId + " corner1");
                    return;
                }
                west = Math.min(first[0], x);
                east = Math.max(first[0], x);
                north = Math.min(first[1], z);
                south = Math.max(first[1], z);
                break;
            }
            case "up":
                up = y;
                break;
            case "down":
                down = y;
                break;
            case "show":
                sayLimits(sender, waterId);
                return;
            default:
                say(sender, "Unknown option \"" + params[1] + "\". " + getCommandUsage(sender));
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
        say(sender, "Limits of dam " + waterId + " changed.");
        sayLimits(sender, waterId);
    }

    private static void sayLimits(ICommandSender sender, int waterId) {
        say(
                sender,
                "Dam " + waterId
                        + ": X "
                        + HEServer.instance.getWaterLimitWest(waterId)
                        + " to "
                        + HEServer.instance.getWaterLimitEast(waterId)
                        + ", Z "
                        + HEServer.instance.getWaterLimitNorth(waterId)
                        + " to "
                        + HEServer.instance.getWaterLimitSouth(waterId)
                        + ", Y "
                        + HEServer.instance.getWaterLimitDown(waterId)
                        + " to "
                        + HEServer.instance.getWaterLimitUp(waterId)
                        + " (controller at Y "
                        + HEServer.instance.getControllerY(waterId)
                        + ")");
        final HEDam dam = HEServer.instance.getDam(waterId);
        if (dam.hasSpillway()) {
            say(
                    sender,
                    "Spillway (lowest opening) at X " + dam.getSpillwayX()
                            + " Y "
                            + dam.getSpillwayY()
                            + " Z "
                            + dam.getSpillwayZ()
                            + ": the water level can rise up to Y "
                            + dam.getSpillwayY());
        } else {
            say(sender, "No spillway found: the reservoir is closed up to its upper limit.");
        }
    }
}
