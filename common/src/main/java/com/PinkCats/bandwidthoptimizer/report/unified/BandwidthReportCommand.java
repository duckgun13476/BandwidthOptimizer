package com.PinkCats.bandwidthoptimizer.report.unified;

import com.PinkCats.bandwidthoptimizer.integration.minecraft.ComponentCompat;


import com.PinkCats.bandwidthoptimizer.integration.minecraft.CommandSourceCompat;
import com.PinkCats.bandwidthoptimizer.report.traffic.PlayerTrafficPeriodArchive;
import com.mojang.brigadier.Command;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.UUID;

public final class BandwidthReportCommand {
    private BandwidthReportCommand() {
    }

    public static int upload(CommandSourceStack source) {
        long now = System.currentTimeMillis();
        BandwidthReportBundle report = new BandwidthReportBundle(
                1,
                UUID.randomUUID().toString(),
                null,
                now,
                "server-admin-player-identifiable",
                UnifiedBandwidthReportCollector.collect("server"),
                PlayerTrafficPeriodArchive.snapshotCurrent(),
                null
        );
        CommandSourceCompat.sendSuccess(source, ComponentCompat.literal("BO report upload started."), false);
        UnifiedBandwidthReportService.uploadWithTrafficHistory(report).whenComplete((result, throwable) -> source.getServer().execute(() -> {
            if (throwable != null) {
                source.sendFailure(ComponentCompat.literal("BO report failed: " + throwable.getMessage()));
                return;
            }
            if (result.viewerUrl() != null && !result.viewerUrl().isBlank()) {
                CommandSourceCompat.sendSuccess(source, ComponentCompat.literal(result.message()), false);
                CommandSourceCompat.sendSuccess(source, viewerLink(result.viewerUrl()), false);
            } else if (result.success()) {
                String suffix = result.localPath() == null ? "" : " File: " + result.localPath();
                CommandSourceCompat.sendSuccess(source, ComponentCompat.literal(result.message() + suffix), false);
            } else {
                source.sendFailure(ComponentCompat.literal(result.message()));
                if (result.localPath() != null) {
                    boolean player = source.getEntity() instanceof ServerPlayer;
                    CommandSourceCompat.sendSuccess(source, player
                            ? ComponentCompat.translatable("command.bandwidthoptimizer.report.saved_file", result.localPath().toString())
                            : ComponentCompat.literal("Server report file: " + result.localPath()), false);
                    if (usesDefaultUploadService()) {
                        CommandSourceCompat.sendSuccess(source, player
                                ? ComponentCompat.translatable("command.bandwidthoptimizer.report.manual_upload")
                                : ComponentCompat.literal("To upload manually, open the BO statistics website and select the saved JSON file:"), false);
                        CommandSourceCompat.sendSuccess(source, viewerLink("https://bostats.torqueflux.com/"), false);
                    } else {
                        CommandSourceCompat.sendSuccess(source, player
                                ? ComponentCompat.translatable("command.bandwidthoptimizer.report.custom_upload")
                                : ComponentCompat.literal("The report is saved on the server; use your configured report service to upload the JSON file."), false);
                    }
                    if (player) {
                        CommandSourceCompat.sendSuccess(source, ComponentCompat.translatable("command.bandwidthoptimizer.report.server_file"), false);
                    }
                }
            }
        }));
        return Command.SINGLE_SUCCESS;
    }

    static boolean usesDefaultUploadService() {
        return UnifiedBandwidthReportService.DEFAULT_UPLOAD_ENDPOINT.equals(System.getProperty(
                UnifiedBandwidthReportService.UPLOAD_ENDPOINT_PROPERTY,
                UnifiedBandwidthReportService.DEFAULT_UPLOAD_ENDPOINT).trim())
                && UnifiedBandwidthReportService.DEFAULT_VIEWER_BASE_URL.equals(System.getProperty(
                UnifiedBandwidthReportService.VIEWER_BASE_URL_PROPERTY,
                UnifiedBandwidthReportService.DEFAULT_VIEWER_BASE_URL).trim());
    }

    static Component viewerLink(String viewerUrl) {
        Component link = ComponentCompat.literal(viewerUrl).withStyle(ChatFormatting.GRAY);
        try {
            URI uri = new URI(viewerUrl);
            String scheme = uri.getScheme();
            if (uri.isAbsolute() && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
                return CommandSourceCompat.viewerLink(uri);
            }
        } catch (URISyntaxException ignored) {
        }
        return link;
    }
}
