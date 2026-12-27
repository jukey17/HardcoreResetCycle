package io.github.jukey17.hardcoreresetcycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunTest {
	private static final Instant NOW = Instant.parse("2030-01-02T03:04:05.678Z");
	private final Run run = new Run(7, 3, NOW);

	private static UUID id(int n) {
		return new UUID(0, n);
	}

	private static Run.Death death(int n) {
		return new Run.Death(id(n), "p" + n, NOW, null);
	}

	private void joinTwo() {
		run.join(id(1));
		run.join(id(2));
	}

	@Test
	void firstDeathIgnoresTheEnd() {
		joinTwo();
		run.enterEnd(NOW);
		assertFalse(run.decide(Rule.FIRST_DEATH));
		assertTrue(run.die(death(1)));
		assertTrue(run.decide(Rule.FIRST_DEATH));
		assertEquals(Run.Reason.FIRST_DEATH, run.decided());
	}

	@Test
	void allDeadNeedsEveryoneAlsoBeforeTheEnd() {
		joinTwo();
		run.die(death(1));
		assertFalse(run.decide(Rule.ALL_DEAD));
		run.die(death(2));
		assertTrue(run.decide(Rule.ALL_DEAD));
		assertEquals(Run.Reason.ALL_DEAD, run.decided());
	}

	@Test
	void theEndChangesTheRule() {
		joinTwo();
		assertTrue(run.enterEnd(NOW));
		assertFalse(run.enterEnd(NOW));
		run.die(death(1));
		assertFalse(run.decide(Rule.FIRST_DEATH_UNTIL_END));
		run.die(death(2));
		assertTrue(run.decide(Rule.FIRST_DEATH_UNTIL_END));
		assertFalse(run.decide(Rule.FIRST_DEATH_UNTIL_END), "decided only once");
		assertEquals(Run.Reason.ALL_DEAD, run.decided());
	}

	@Test
	void beforeTheEndOneDeathIsEnough() {
		joinTwo();
		run.die(death(1));
		assertTrue(run.decide(Rule.FIRST_DEATH_UNTIL_END));
		assertEquals(Run.Reason.FIRST_DEATH, run.decided());
	}

	@Test
	void anEmptyServerIsNotAWipe() {
		run.enterEnd(NOW);
		assertFalse(run.decide(Rule.ALL_DEAD));
	}

	@Test
	void aForcedResetIsFinal() {
		run.join(id(1));
		assertTrue(run.force(null));
		assertFalse(run.force(null));
		assertFalse(run.join(id(2)));
		run.die(death(1));
		assertFalse(run.decide(Rule.FIRST_DEATH));
		assertEquals(Run.Reason.FORCED, run.decided());
	}

	@Test
	void repeatedDeathAndReconnectCountOnce() {
		assertTrue(run.join(id(1)));
		assertFalse(run.join(id(1)));
		assertTrue(run.die(death(1)));
		assertFalse(run.die(death(1)));
		assertEquals(1, run.deaths().size());
		assertEquals(1, run.joinedCount());
	}

	@Test
	void savedRunIsRestored() {
		joinTwo();
		run.enterEnd(NOW);
		run.die(new Run.Death(id(1), ".Bedrock name", NOW, new Run.Position("minecraft:the_end", -1, 64, 2)));
		run.die(death(2));
		run.place(id(1));
		run.decide(Rule.ALL_DEAD);
		run.markRequested();
		Run loaded = Run.load(run.save());
		assertEquals(run.save(), loaded.save());
		assertEquals(3, loaded.number);
		assertEquals(".Bedrock name", loaded.deaths().getFirst().name());
		assertEquals(new Run.Position("minecraft:the_end", -1, 64, 2), loaded.deaths().getFirst().position());
		assertNull(loaded.deaths().getLast().position());
		assertTrue(loaded.requested());
		assertTrue(loaded.isPlaced(id(1)));
	}

	@Test
	void damagedRunIsRejected() {
		String good = run.save();
		for (String bad : new String[] {"", good.substring(0, good.length() - 2), good.replace("run_id=7", "run_id=0"), good.replace("end\n", "x\nend\n"),
				good.replace("end\n", "death=1 2\nend\n"), good.replace("end\n", "death_pos=" + id(1) + " w 1 2 3 4\nend\n"), good.replace("number=", "run=")}) {
			assertThrows(RuntimeException.class, () -> Run.load(bad), bad);
		}
	}

	@Test
	void theReasonOfAnotherPluginIsKept() {
		assertTrue(run.force("from the\nportal "));
		assertEquals("from the portal", Run.load(run.save()).forcedReason());
	}

	@Test
	void stampSetsOnlyTheNewDeaths() {
		run.die(death(1));
		run.die(death(2));
		run.stamp(1, NOW.plusSeconds(5));
		assertEquals(NOW, run.deaths().getFirst().time());
		assertEquals(NOW.plusSeconds(5), run.deaths().getLast().time());
	}
}
