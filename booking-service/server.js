const express = require('express');
const path = require('node:path');
const db = require('./db');

const app = express();
app.set('view engine', 'ejs');
app.set('views', path.join(__dirname, 'views'));
app.use(express.static(path.join(__dirname, 'public')));
app.use(express.urlencoded({ extended: true }));

app.get('/', (req, res) => {
  res.render('index', {
    resources: db.listResources(),
    error: req.query.error,
    success: req.query.success,
  });
});

app.post('/resources', (req, res) => {
  const name = (req.body.name || '').trim();
  const description = (req.body.description || '').trim();
  const createdBy = (req.body.createdBy || '').trim();

  if (!name || !createdBy) {
    return res.redirect('/?error=' + encodeURIComponent('Resource name and your name are required.'));
  }

  const resource = db.createResource({ name, description, createdBy });
  res.redirect('/resources/' + resource.id + '?success=' + encodeURIComponent('Resource created.'));
});

app.get('/resources/:id', (req, res) => {
  const resource = db.getResource(req.params.id);
  if (!resource) {
    return res.redirect('/?error=' + encodeURIComponent('Resource not found.'));
  }
  res.render('resource', {
    resource,
    bookings: db.listUpcomingBookings(resource.id),
    error: req.query.error,
    success: req.query.success,
    form: {},
  });
});

app.post('/resources/:id/bookings', (req, res) => {
  const resource = db.getResource(req.params.id);
  if (!resource) {
    return res.redirect('/?error=' + encodeURIComponent('Resource not found.'));
  }

  const bookedBy = (req.body.bookedBy || '').trim();
  const startTime = req.body.startTime || '';
  const endTime = req.body.endTime || '';
  const redirectBack = (error) =>
    res.render('resource', {
      resource,
      bookings: db.listUpcomingBookings(resource.id),
      error,
      success: null,
      form: { bookedBy, startTime, endTime },
    });

  if (!bookedBy || !startTime || !endTime) {
    return redirectBack('Your name, a start time, and an end time are all required.');
  }

  const start = new Date(startTime);
  const end = new Date(endTime);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return redirectBack('Could not understand that start/end time.');
  }
  if (end <= start) {
    return redirectBack('End time must be after the start time.');
  }
  if (start < new Date()) {
    return redirectBack('You cannot book a time slot in the past.');
  }

  const startIso = start.toISOString();
  const endIso = end.toISOString();
  const conflict = db.findConflict(resource.id, startIso, endIso);
  if (conflict) {
    return redirectBack(
      `Sorry, "${resource.name}" is already booked by ${conflict.booked_by} from ` +
        `${formatRange(conflict.start_time, conflict.end_time)}.`
    );
  }

  db.createBooking({ resourceId: resource.id, bookedBy, startIso, endIso });
  res.redirect('/resources/' + resource.id + '?success=' + encodeURIComponent('Booking confirmed.'));
});

app.post('/resources/:id/bookings/:bookingId/cancel', (req, res) => {
  const booking = db.getBooking(req.params.bookingId);
  if (booking && String(booking.resource_id) === req.params.id) {
    db.deleteBooking(booking.id);
  }
  res.redirect('/resources/' + req.params.id + '?success=' + encodeURIComponent('Booking cancelled.'));
});

function formatRange(startIso, endIso) {
  const opts = { dateStyle: 'medium', timeStyle: 'short' };
  return `${new Date(startIso).toLocaleString(undefined, opts)} - ${new Date(endIso).toLocaleTimeString(undefined, { timeStyle: 'short' })}`;
}

app.locals.formatRange = formatRange;

const port = process.env.PORT || 3000;
app.listen(port, () => {
  console.log(`Booking service listening on http://localhost:${port}`);
});
