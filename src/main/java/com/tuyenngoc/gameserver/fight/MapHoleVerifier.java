package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.network.Message;
import lombok.extern.slf4j.Slf4j;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Compares client-reported map holes against server-dug holes and builds {@link Cmd#CHECK_MAKE_HOLE}
 * ack ({@code action = 1}) and tile resync ({@code action = 0}) packets.
 */
@Slf4j
public final class MapHoleVerifier {

    /**
     * Maximum payload size for a non-raw encrypted packet ({@code Cmd.CHECK_MAKE_HOLE} uses a 2-byte unsigned length).
     */
    static final int MAX_RESYNC_PACKET_BYTES = 65_535;

    /**
     * Maximum number of tiles encodable in a single resync packet ({@code nMap} is read as a signed byte on client).
     */
    static final int MAX_TILES_PER_PACKET = 127;

    private static final int RESYNC_HEADER_BYTES = 2; // byte action (0) + byte nMap
    private static final int TILE_HEADER_BYTES = 6;   // short mapIndex + int len
    static final int CLIENT_HOLE_RECORD_BYTES = 7;    // short tileIndex + short x + short y + byte holeType

    private MapHoleVerifier() {
    }

    /**
     * Outcome of comparing client holes with server holes dug since the client's last ack.
     *
     * @param unknownClientHoles centers reported by the client that the server did not dig in this span
     * @param missingServerHoles centers dug by the server that the client did not report in this span
     * @param tilesToResync      valid tile indices that need to be resynced to the client
     */
    public record VerificationResult(
            List<MapHole> unknownClientHoles,
            List<MapHole> missingServerHoles,
            List<Integer> tilesToResync
    ) {
        public boolean isMatched() {
            return unknownClientHoles.isEmpty() && missingServerHoles.isEmpty();
        }
    }

    /**
     * Parses client-reported holes from a {@link Cmd#CHECK_MAKE_HOLE} payload.
     * The client writes {@code vHoleInfo.size()} with {@code writeByte} (wrapping mod 256) before writing all elements,
     * so when the remaining byte count matches an exact wrapped multiple we read all available records.
     */
    public static List<MapHole> parseClientHoles(DataInputStream dis) throws IOException {
        int declaredCount = dis.readUnsignedByte();
        int availableRecords = dis.available() / CLIENT_HOLE_RECORD_BYTES;
        int count = (availableRecords > declaredCount && (availableRecords & 0xFF) == declaredCount)
                ? availableRecords
                : Math.min(declaredCount, availableRecords);

        List<MapHole> holes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            short tileIndex = dis.readShort();
            short x = dis.readShort();
            short y = dis.readShort();
            byte holeType = dis.readByte();
            holes.add(new MapHole(tileIndex, x, y, holeType));
        }
        return holes;
    }

    /**
     * Compares explosion centers and hole mask types reported by a client against those dug by the server in the same span.
     *
     * @param serverHolesSinceAck holes dug by the server since this client's last ack
     * @param clientHoles         holes reported by the client in {@link Cmd#CHECK_MAKE_HOLE}
     * @param tileCount           number of tiles currently loaded in {@link FightMapManager}
     * @return verification result including the tile indices that should be resynced
     */
    public static VerificationResult verify(List<MapHole> serverHolesSinceAck, List<MapHole> clientHoles, int tileCount) {
        Set<Long> serverKeys = new HashSet<>();
        for (MapHole s : serverHolesSinceAck) {
            serverKeys.add(holeKey(s));
        }

        // So theo tâm vụ nổ và loại mask hố, không so từng mảnh vì hai bên có thể ghi thứ tự/số mảnh khác nhau cho cùng một phát bắn
        Set<Long> clientKeys = new HashSet<>();
        List<MapHole> unknownClient = new ArrayList<>();
        Set<Integer> resyncTileSet = new LinkedHashSet<>();

        for (MapHole c : clientHoles) {
            long key = holeKey(c);
            boolean firstSeen = clientKeys.add(key);
            if (!serverKeys.contains(key)) {
                if (firstSeen) {
                    unknownClient.add(c);
                }
                addIfValidTile(resyncTileSet, c.tileIndex(), tileCount);
            }
        }

        Set<Long> missingKeysSeen = new HashSet<>();
        List<MapHole> missingServer = new ArrayList<>();
        for (MapHole s : serverHolesSinceAck) {
            long key = holeKey(s);
            if (!clientKeys.contains(key)) {
                if (missingKeysSeen.add(key)) {
                    missingServer.add(s);
                }
                addIfValidTile(resyncTileSet, s.tileIndex(), tileCount);
            }
        }

        return new VerificationResult(unknownClient, missingServer, new ArrayList<>(resyncTileSet));
    }

    /**
     * Builds one or more {@link Cmd#CHECK_MAKE_HOLE} resync messages ({@code action = 0}) covering the requested tiles.
     * Batches tiles so each message stays within the 2-byte unsigned packet length limit ({@value #MAX_RESYNC_PACKET_BYTES} bytes).
     * Tiles that individually exceed the packet limit are skipped with a warning to avoid corrupting the TCP stream.
     *
     * @param tileIndices indices of tiles to resync
     * @param mapTiles    current server map tiles
     * @return list of resync messages ready to send
     */
    public static List<Message> buildResyncMessages(List<Integer> tileIndices, List<MapTile> mapTiles) throws IOException {
        List<Message> messages = new ArrayList<>();
        if (tileIndices.isEmpty()) {
            return messages;
        }

        List<Integer> currentBatch = new ArrayList<>();
        int currentBytes = RESYNC_HEADER_BYTES;

        for (int tileIndex : tileIndices) {
            if (tileIndex < 0 || tileIndex >= mapTiles.size()) {
                continue;
            }
            MapTile tile = mapTiles.get(tileIndex);
            if (tile == null || tile.getImage() == null || tile.getImage().getPixelData() == null) {
                continue;
            }
            int[] pixels = tile.getImage().getPixelData();
            long tileBytesLong = TILE_HEADER_BYTES + 4L * pixels.length;
            if (RESYNC_HEADER_BYTES + tileBytesLong > MAX_RESYNC_PACKET_BYTES) {
                // Lệnh -92 dùng độ dài 2 byte (tối đa 65535); gửi tile lớn hơn sẽ tràn độ dài và hỏng luồng TCP
                log.warn("Skip resync for tile {} ({} pixels, {} bytes exceeds packet limit {})",
                        tileIndex, pixels.length, RESYNC_HEADER_BYTES + tileBytesLong, MAX_RESYNC_PACKET_BYTES);
                continue;
            }
            int tileBytes = (int) tileBytesLong;

            if (!currentBatch.isEmpty()
                    && (currentBatch.size() >= MAX_TILES_PER_PACKET || currentBytes + tileBytes > MAX_RESYNC_PACKET_BYTES)) {
                messages.add(encodeResyncBatch(currentBatch, mapTiles));
                currentBatch.clear();
                currentBytes = RESYNC_HEADER_BYTES;
            }

            currentBatch.add(tileIndex);
            currentBytes += tileBytes;
        }

        if (!currentBatch.isEmpty()) {
            messages.add(encodeResyncBatch(currentBatch, mapTiles));
        }
        return messages;
    }

    /**
     * Builds a {@link Cmd#CHECK_MAKE_HOLE} ack message ({@code action = 1}) so the client clears {@code MM.vHoleInfo}.
     */
    public static Message buildAckMessage() throws IOException {
        Message ms = new Message(Cmd.CHECK_MAKE_HOLE);
        DataOutputStream ds = ms.writer();
        ds.writeByte(1);
        ds.flush();
        return ms;
    }

    private static Message encodeResyncBatch(List<Integer> batch, List<MapTile> mapTiles) throws IOException {
        Message ms = new Message(Cmd.CHECK_MAKE_HOLE);
        DataOutputStream ds = ms.writer();
        ds.writeByte(0);
        ds.writeByte(batch.size());
        for (int tileIndex : batch) {
            int[] pixels = mapTiles.get(tileIndex).getImage().getPixelData();
            ds.writeShort(tileIndex);
            ds.writeInt(pixels.length);
            for (int px : pixels) {
                ds.writeInt(px);
            }
        }
        ds.flush();
        return ms;
    }

    private static void addIfValidTile(Set<Integer> target, int tileIndex, int tileCount) {
        if (tileIndex >= 0 && tileIndex < tileCount) {
            target.add(tileIndex);
        }
    }

    private static long holeKey(MapHole hole) {
        return ((long) (hole.x() & 0xFFFF) << 24)
                | ((long) (hole.y() & 0xFFFF) << 8)
                | (MapHole.holeMaskIndex(hole.holeType()) & 0xFFL);
    }
}
