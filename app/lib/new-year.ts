// Keep the seasonal welcome local to Nepal's New Year week.
export const NEW_YEAR_START = Date.parse("2027-01-01T00:00:00+05:45");
export const NEW_YEAR_END = Date.parse("2027-01-08T00:00:00+05:45");

export const welcomeIsActive = (now: number) =>
  now >= NEW_YEAR_START && now < NEW_YEAR_END;
