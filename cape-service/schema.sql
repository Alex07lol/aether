CREATE TABLE IF NOT EXISTS capes (
  uuid TEXT PRIMARY KEY NOT NULL CHECK(length(uuid) = 32),
  cape TEXT NOT NULL CHECK(length(cape) <= 10928),
  updated INTEGER NOT NULL
) WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS offline_capes (
  uuid TEXT PRIMARY KEY NOT NULL CHECK(length(uuid) = 32 AND substr(uuid,13,1)='3'),
  owner TEXT NOT NULL,
  cape TEXT NOT NULL CHECK(length(cape) <= 10928),
  updated INTEGER NOT NULL
) WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS cape_media (
  uuid TEXT NOT NULL,
  part INTEGER NOT NULL,
  version TEXT NOT NULL,
  data TEXT NOT NULL,
  PRIMARY KEY(uuid,part)
) WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS active_players (
  uuid TEXT PRIMARY KEY NOT NULL CHECK(length(uuid) = 32),
  last_seen INTEGER NOT NULL
) WITHOUT ROWID;
