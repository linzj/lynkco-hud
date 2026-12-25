package dev.lynkcohud;

import static org.junit.Assert.*;

import org.junit.Test;

public class GuidanceModelTest {
    private final GuidanceModel m = new GuidanceModel();

    private int send(int id, String data, long now) {
        return m.onPacket("{\"protocolId\":" + id + ",\"data\":" + data + "}", now);
    }

    private void guide(long now) {
        send(30407, "{\"type\":0,\"newIcon\":3,\"segRemainDis\":350,\"routeRemainDis\":12300,\"routeRemainTime\":600,"
                + "\"curRoadName\":\"甲路\",\"nextRoadName\":\"乙路\"}", now);
    }

    @Test public void guideInfoIsShown() {
        guide(1000);
        Guidance g = m.snapshot(1000);
        assertEquals(Guidance.Status.ACTIVE, g.status);
        assertEquals(Turn.RIGHT, g.turn);
        assertEquals(350, g.turnMeters);
        assertEquals("乙路", g.nextRoad);
    }

    @Test public void stopHidesAndIgnoresLateGuideUntilNextStart() {
        guide(0);
        send(30200, "{\"autoStatus\":17}", 1);
        guide(2);
        assertEquals(Guidance.Status.IDLE, m.snapshot(2).status);
        send(30200, "{\"autoStatus\":16}", 3);
        guide(4);
        assertEquals(Guidance.Status.ACTIVE, m.snapshot(4).status);
    }

    @Test public void staleDataLosesTurnDistanceLanesAndLightThenExpires() {
        guide(0);
        send(30424, "{\"trafficLaneEnabled\":true,\"trafficLaneInfos\":[{\"trafficLaneIcon\":0,\"trafficLaneAdvised\":true}]}", 0);
        send(80189, "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":90}", GuidanceModel.STALE_MS - 1);
        assertEquals(Signal.Color.RED, m.snapshot(GuidanceModel.STALE_MS - 1).signals.get(0).color);
        Guidance g = m.snapshot(GuidanceModel.STALE_MS);
        assertEquals(Guidance.Status.STALE, g.status);
        assertEquals(-1, g.turnMeters);
        assertEquals(-1, g.remainSeconds);
        assertEquals(-1, g.remainMeters);
        assertTrue(g.lanes.isEmpty());
        assertTrue(g.signals.isEmpty());
        assertEquals(Turn.NONE, g.turn);
        assertNull(g.traffic);
        assertEquals(Guidance.Status.IDLE, m.snapshot(GuidanceModel.EXPIRE_MS).status);
    }

    @Test public void countdownUsesTheRedFieldForEveryColour() {
        guide(0);
        send(80189, "{\"trafficLightStatus\":5,\"redLightCountDownSeconds\":20,\"greenLightCountDownSeconds\":77,\"dir\":1}", 0);
        Signal s = m.snapshot(2100).signals.get(0);
        assertEquals(Signal.Color.GREEN, s.color);
        assertEquals(18, s.seconds);
        assertEquals(Turn.LEFT, s.turn);
        assertTrue(m.snapshot(GuidanceModel.LIGHT_EXPIRE_MS).signals.isEmpty());
        send(80189, "{\"trafficLightStatus\":99}", 100);
        assertTrue(m.snapshot(100).signals.isEmpty());
    }

    private static final String LANES = "{\"trafficLaneEnabled\":true,\"trafficLaneInfos\":[{\"trafficLaneIcon\":1,\"trafficLaneType\":0},"
            + "{\"trafficLaneIcon\":0,\"trafficLaneType\":1},{\"trafficLaneIcon\":0,\"trafficLaneType\":7}]}";

    @Test public void cruiseShowsLanesAndSignalsUntilNavigationStarts() {
        send(30424, LANES, 0);
        send(80194, "{\"data\":[{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":9,\"dir\":1},{\"trafficLightStatus\":7},"
                + "{\"trafficLightStatus\":5,\"dir\":9}]}", 0);
        Guidance g = m.snapshot(0);
        assertEquals(Guidance.Status.CRUISE, g.status);
        assertEquals(2, g.lanes.size());
        assertTrue(g.lanes.get(1).bus);
        assertEquals(2, g.signals.size());
        assertEquals(Turn.NONE, g.signals.get(1).turn);
        guide(1);
        g = m.snapshot(1);
        assertEquals(Guidance.Status.ACTIVE, g.status);
        assertTrue(g.lanes.isEmpty());
        assertTrue(g.signals.isEmpty());
        send(80194, "{\"data\":[{\"trafficLightStatus\":2}]}", 2);
        assertTrue(m.snapshot(2).signals.isEmpty());
        send(30200, "{\"autoStatus\":17}", 3);
        send(30424, LANES, 4);
        assertEquals(Guidance.Status.CRUISE, m.snapshot(4).status);
        assertEquals(Guidance.Status.IDLE, m.snapshot(4 + GuidanceModel.STALE_MS).status);
    }

    @Test public void trafficBar() {
        String all = "{\"totalDistance\":1000,\"remainDistance\":750,\"tmcInfoList\":[{\"status\":1,\"distance\":500},{\"status\":3,\"distance\":500}]}";
        send(30435, all, 0);
        assertNull(m.snapshot(0).traffic);
        guide(0);
        send(30435, all, 0);
        Traffic t = m.snapshot(0).traffic;
        assertEquals(0.25f, t.progress, 1e-6);
        assertEquals(0.5f, t.end[0], 1e-6);
        assertEquals(1f, t.end[1], 1e-6);
        assertNull(m.snapshot(GuidanceModel.TRAFFIC_EXPIRE_MS).traffic);
        send(30435, all.replace("\"distance\":500}]", "\"distance\":250}]"), 0); // 只含剩余路段
        assertEquals(0f, m.snapshot(0).traffic.progress, 0);
        for (String bad : new String[] {"{}", all.replace("750", "1001"), all.replace("500", "-5"), all.replace("500", "9999999999")}) {
            send(30435, bad, 0);
            assertNull(bad, m.snapshot(0).traffic);
        }
    }

    @Test public void unknownLaneKeepsItsPlace() {
        guide(0);
        send(30424, "{\"trafficLaneEnabled\":true,\"trafficLaneInfos\":[{\"trafficLaneIcon\":1},{\"trafficLaneIcon\":65},"
                + "{\"trafficLaneIcon\":4,\"trafficLaneAdvised\":1}]}", 0);
        Guidance g = m.snapshot(0);
        assertEquals(3, g.lanes.size());
        assertEquals("?", g.lanes.get(1).label);
        assertEquals("SR", g.lanes.get(2).dirs);
        assertTrue(g.lanes.get(2).advised);
    }

    @Test public void malformedInputIsRejected() {
        for (String s : new String[] {null, "", "x", "[]", "{}", "{\"protocolId\":30407}", "{\"protocolId\":30407,\"data\":[]}"}) {
            assertEquals(-1, m.onPacket(s, 0));
        }
        assertEquals(-1, m.onPacket(new String(new char[GuidanceModel.MAX_PACKET_CHARS + 1]), 0));
        send(30407, "{\"type\":\"bad\"}", 0);
        assertEquals(Guidance.Status.IDLE, m.snapshot(0).status);
        send(30407, "{\"type\":1,\"segRemainDis\":-50,\"nextRoadName\":null}", 0);
        assertEquals(-1, m.snapshot(0).turnMeters);
        assertEquals("", m.snapshot(0).nextRoad);
    }

    @Test public void turnCodes() {
        assertEquals(Turn.LEFT, Turn.fromCode(2));
        assertEquals(Turn.LEFT, Turn.fromCode(102));
        assertEquals(Turn.RIGHT, Turn.fromCode(3));
        assertEquals(Turn.UTURN_LEFT, Turn.fromCode(8));
        assertEquals(Turn.UTURN_RIGHT, Turn.fromCode(19));
        assertEquals(Turn.KEEP_LEFT, Turn.fromCode(65));
        assertEquals(Turn.UNKNOWN, Turn.fromCode(-1));
        assertEquals(Turn.UNKNOWN, Turn.fromCode(150));
        assertEquals(3, Turn.exitNumber(12, 3));
        assertEquals(3, Turn.exitNumber(123, 0));
        assertEquals(0, Turn.exitNumber(2, 3));
    }

    @Test public void laneTableEndsWhereExpected() {
        assertEquals("LV", Lane.fromCode(83, false).dirs);
        assertEquals("LSU", Lane.fromCode(71, false).dirs);
        assertEquals("LSU", Lane.fromCode(49, false).dirs);
        assertEquals("公交", Lane.fromCode(54, false).label);
        assertEquals("可变", Lane.fromCode(62, false).label);
        assertEquals("?", Lane.fromCode(84, false).label);
    }

    @Test public void distances() {
        assertEquals("999米", Guidance.distance(999));
        assertEquals("1.0公里", Guidance.distance(1000));
        assertEquals("120公里", Guidance.distance(120_500));
        assertEquals("", Guidance.distance(-1));
    }
}
