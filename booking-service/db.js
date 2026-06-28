const path = require('node:path');
const { DatabaseSync } = require('node:sqlite');

const dbPath = process.env.BOOKING_DB_PATH || path.join(__dirname, 'booking.sqlite');
const db = new DatabaseSync(dbPath);

db.exec(`
  CREATE TABLE IF NOT EXISTS resources (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    description TEXT,
    created_by TEXT NOT NULL,
    created_at TEXT NOT NULL
  );

  CREATE TABLE IF NOT EXISTS bookings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    resource_id INTEGER NOT NULL REFERENCES resources(id) ON DELETE CASCADE,
    booked_by TEXT NOT NULL,
    start_time TEXT NOT NULL,
    end_time TEXT NOT NULL,
    created_at TEXT NOT NULL
  );
`);

function listResources() {
  return db.prepare('SELECT * FROM resources ORDER BY name COLLATE NOCASE').all();
}

function getResource(id) {
  return db.prepare('SELECT * FROM resources WHERE id = ?').get(id);
}

function createResource({ name, description, createdBy }) {
  const result = db
    .prepare('INSERT INTO resources (name, description, created_by, created_at) VALUES (?, ?, ?, ?)')
    .run(name, description || null, createdBy, new Date().toISOString());
  return getResource(result.lastInsertRowid);
}

function listUpcomingBookings(resourceId, fromIso = new Date().toISOString()) {
  return db
    .prepare('SELECT * FROM bookings WHERE resource_id = ? AND end_time > ? ORDER BY start_time')
    .all(resourceId, fromIso);
}

function findConflict(resourceId, startIso, endIso) {
  return db
    .prepare(
      'SELECT * FROM bookings WHERE resource_id = ? AND start_time < ? AND end_time > ? ORDER BY start_time LIMIT 1'
    )
    .get(resourceId, endIso, startIso);
}

function createBooking({ resourceId, bookedBy, startIso, endIso }) {
  const result = db
    .prepare(
      'INSERT INTO bookings (resource_id, booked_by, start_time, end_time, created_at) VALUES (?, ?, ?, ?, ?)'
    )
    .run(resourceId, bookedBy, startIso, endIso, new Date().toISOString());
  return db.prepare('SELECT * FROM bookings WHERE id = ?').get(result.lastInsertRowid);
}

function getBooking(id) {
  return db.prepare('SELECT * FROM bookings WHERE id = ?').get(id);
}

function deleteBooking(id) {
  db.prepare('DELETE FROM bookings WHERE id = ?').run(id);
}

module.exports = {
  listResources,
  getResource,
  createResource,
  listUpcomingBookings,
  findConflict,
  createBooking,
  getBooking,
  deleteBooking,
};
