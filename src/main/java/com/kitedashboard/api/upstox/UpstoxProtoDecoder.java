package com.kitedashboard.api.upstox;

import lombok.extern.slf4j.Slf4j;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal manual decoder for Upstox market data feed protobuf messages.
 *
 * The WebSocket sends binary protobuf (LTPC mode) with this structure:
 *
 *   FeedResponse {
 *     map<string, Feed> feeds = 1;   // wire: repeated length-delimited map entries
 *   }
 *   Feed {
 *     LTPC ltpc = 2;                 // wire: field 2, length-delimited
 *   }
 *   LTPC {
 *     double ltp = 1;               // wire: field 1, 64-bit fixed (IEEE 754)
 *     int64  ltt = 2;               // wire: field 2, varint
 *     int64  ltq = 3;               // wire: field 3, varint
 *     double cp  = 4;               // wire: field 4, 64-bit fixed (previous close)
 *   }
 *
 * Protobuf wire types:
 *   0 = varint, 1 = 64-bit, 2 = length-delimited, 5 = 32-bit
 *
 * Returns: Map of instrumentKey → [ltp, previousClose]
 */
@Slf4j
public class UpstoxProtoDecoder {

    public Map<String, double[]> decode(byte[] bytes) {
        Map<String, double[]> result = new HashMap<>();
        try {
            ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            parseMessage(buf, buf.limit(), result, 0);
        } catch (Exception e) {
            log.debug("Proto decode error: {}", e.getMessage());
        }
        return result;
    }

    /**
     * Recursive protobuf message parser.
     *
     * @param depth  0=FeedResponse, 1=MapEntry, 2=Feed, 3=LTPC
     * @param ctx    mutable decode context passed by reference through recursion
     */
    private void parseMessage(ByteBuffer buf, int limit,
                              Map<String, double[]> result, int depth) {
        // Context: current map entry key and LTPC values
        // We use a simple array as mutable holder: [ltp, cp]
        String[] keyHolder = {null};
        double[] priceHolder = {0, 0};

        while (buf.position() < limit) {
            int tag      = (int) readVarint(buf);
            int fieldNum = tag >>> 3;
            int wireType = tag & 0x07;

            switch (wireType) {
                case 0 -> readVarint(buf);  // skip varint

                case 1 -> {  // 64-bit
                    double val = buf.getDouble();
                    if (depth == 3) {  // inside LTPC
                        if (fieldNum == 1) priceHolder[0] = val;  // ltp
                        if (fieldNum == 4) priceHolder[1] = val;  // cp
                    }
                }

                case 2 -> {  // length-delimited
                    int len = (int) readVarint(buf);
                    int end = buf.position() + len;
                    end = Math.min(end, buf.limit());

                    if (depth == 0 && fieldNum == 1) {
                        // FeedResponse.feeds map entry
                        String[] entryKey    = {null};
                        double[] entryPrices = {0, 0};
                        parseMapEntry(buf, end, result, entryKey, entryPrices);
                        if (entryKey[0] != null && entryPrices[0] > 0) {
                            result.put(entryKey[0], entryPrices);
                        }
                    } else if (depth == 1 && fieldNum == 1) {
                        // Map entry key (string)
                        byte[] strBytes = new byte[len];
                        buf.get(strBytes);
                        keyHolder[0] = new String(strBytes, java.nio.charset.StandardCharsets.UTF_8);
                        continue; // already consumed len bytes
                    } else if (depth == 1 && fieldNum == 2) {
                        // Map entry value = Feed message
                        int feedEnd = buf.position() + len;
                        parseFeed(buf, feedEnd, priceHolder);
                        buf.position(Math.min(feedEnd, buf.limit()));
                        continue;
                    } else if (depth == 2 && fieldNum == 2) {
                        // Feed.ltpc = LTPC message
                        int ltpcEnd = buf.position() + len;
                        parseLtpc(buf, ltpcEnd, priceHolder);
                        buf.position(Math.min(ltpcEnd, buf.limit()));
                        continue;
                    } else {
                        buf.position(end);
                    }
                }

                case 5 -> buf.getInt(); // 32-bit, skip
                default -> { return; }  // unknown wire type — stop parsing
            }
        }
    }

    private void parseMapEntry(ByteBuffer buf, int limit,
                               Map<String, double[]> result,
                               String[] keyOut, double[] pricesOut) {
        while (buf.position() < limit) {
            int tag      = (int) readVarint(buf);
            int fieldNum = tag >>> 3;
            int wireType = tag & 0x07;

            if (wireType == 2) {
                int len = (int) readVarint(buf);
                int end = Math.min(buf.position() + len, buf.limit());

                if (fieldNum == 1) {
                    // Key = string
                    byte[] strBytes = new byte[Math.min(len, buf.remaining())];
                    buf.get(strBytes);
                    keyOut[0] = new String(strBytes, java.nio.charset.StandardCharsets.UTF_8);
                } else if (fieldNum == 2) {
                    // Value = Feed message
                    parseFeed(buf, end, pricesOut);
                    buf.position(Math.min(end, buf.limit()));
                } else {
                    buf.position(end);
                }
            } else {
                skipField(buf, wireType);
            }
        }
    }

    private void parseFeed(ByteBuffer buf, int limit, double[] pricesOut) {
        while (buf.position() < limit) {
            int tag      = (int) readVarint(buf);
            int fieldNum = tag >>> 3;
            int wireType = tag & 0x07;

            if (wireType == 2) {
                int len = (int) readVarint(buf);
                int end = Math.min(buf.position() + len, buf.limit());
                if (fieldNum == 2) {
                    // Feed.ltpc
                    parseLtpc(buf, end, pricesOut);
                }
                buf.position(Math.min(end, buf.limit()));
            } else {
                skipField(buf, wireType);
            }
        }
    }

    private void parseLtpc(ByteBuffer buf, int limit, double[] pricesOut) {
        while (buf.position() < limit) {
            int tag      = (int) readVarint(buf);
            int fieldNum = tag >>> 3;
            int wireType = tag & 0x07;

            if (wireType == 1) {
                double val = buf.getDouble();
                if (fieldNum == 1) pricesOut[0] = val;  // ltp
                if (fieldNum == 4) pricesOut[1] = val;  // cp (previous close)
            } else {
                skipField(buf, wireType);
            }
        }
    }

    private long readVarint(ByteBuffer buf) {
        long result = 0;
        int  shift  = 0;
        while (buf.hasRemaining()) {
            byte b = buf.get();
            result |= ((long)(b & 0x7F)) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        return result;
    }

    private void skipField(ByteBuffer buf, int wireType) {
        switch (wireType) {
            case 0 -> readVarint(buf);
            case 1 -> { if (buf.remaining() >= 8) buf.position(buf.position() + 8); }
            case 2 -> { int len = (int) readVarint(buf); buf.position(Math.min(buf.position() + len, buf.limit())); }
            case 5 -> { if (buf.remaining() >= 4) buf.position(buf.position() + 4); }
        }
    }
}
