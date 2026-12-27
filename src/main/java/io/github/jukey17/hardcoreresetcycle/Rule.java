package io.github.jukey17.hardcoreresetcycle;

/** When a run ends. The ids are the values of rule in config.yml. */
enum Rule {
	FIRST_DEATH("first-death"), ALL_DEAD("all-dead"), FIRST_DEATH_UNTIL_END("first-death-until-end");

	final String id;

	Rule(String id) {
		this.id = id;
	}

	static Rule of(String id) {
		for (Rule rule : values()) {
			if (rule.id.equals(id)) {
				return rule;
			}
		}
		throw new IllegalArgumentException("invalid rule: " + id);
	}

	/** Whether every participant has to die. */
	boolean needsAll(boolean endEntered) {
		return this == ALL_DEAD || this == FIRST_DEATH_UNTIL_END && endEntered;
	}
}
