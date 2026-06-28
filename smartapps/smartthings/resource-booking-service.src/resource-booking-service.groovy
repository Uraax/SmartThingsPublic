/**
 *  Resource Booking Service
 *
 *  Copyright 2026 SmartThings
 *
 *  Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License. You may obtain a copy of the License at:
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software distributed under the License is distributed
 *  on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License
 *  for the specific language governing permissions and limitations under the License.
 *
 *  Turns a shared resource (laundry room, sauna, guest parking spot, tool shed, etc.) into
 *  something other people can book online. Install one instance of this SmartApp per
 *  resource and give it a name on the settings page (e.g. "Laundry Room" or "Sauna").
 *  Anyone who has access to this location can open that installed SmartApp and reserve a
 *  time slot; requests that overlap an existing booking are rejected. An optional
 *  switch/lock can be turned on or unlocked automatically for the duration of each booking,
 *  and everyone on the notification list is kept up to date.
 *
 *  Author: SmartThings
 */
definition(
    name: "Resource Booking Service",
    namespace: "smartthings",
    author: "SmartThings",
    description: "Turn a shared resource like a laundry room or sauna into something others can book online. Install one instance per resource.",
    category: "Convenience",
    iconUrl: "https://s3.amazonaws.com/smartapp-icons/Convenience/Cat-Convenience.png",
    iconX2Url: "https://s3.amazonaws.com/smartapp-icons/Convenience/Cat-Convenience@2x.png"
)

preferences {
    page(name: "mainPage")
}

def mainPage() {
    dynamicPage(name: "mainPage", title: "Resource Booking Service", install: true, uninstall: true) {
        section("Resource") {
            label title: "Resource name (e.g. Laundry Room, Sauna)", required: false, defaultValue: "Shared Resource"
            input "resourceDevice", "capability.switch", title: "Device to turn on/off for each booking (optional)", required: false
        }
        section("Booking rules") {
            input "minBookingMinutes", "number", title: "Minimum booking length (minutes)", required: false, defaultValue: 30
            input "maxBookingMinutes", "number", title: "Maximum booking length (minutes)", required: false, defaultValue: 240
        }
        section("Notifications") {
            input("recipients", "contact", title: "Send notifications to") {
                input "sendPush", "enum", title: "Push Notification", required: false, options: ["Yes", "No"]
                input "phone1", "phone", title: "Phone Number", required: false
            }
        }
        section("Book a time slot") {
            paragraph "Anyone with access to this location can use the fields below to reserve \"${resourceName()}\". Pick a date and a start/end time, enter your name, then tap Done. To make another booking later, just come back and fill these fields in again."
            input "bookedBy", "text", title: "Your name", required: false
            input "bookingDate", "date", title: "Date", required: false
            input "startTime", "time", title: "Start time", required: false
            input "endTime", "time", title: "End time", required: false
        }
        section("Upcoming bookings") {
            paragraph upcomingBookingsSummary()
        }
    }
}

def installed() {
    log.debug "Installed with settings: ${settings}"
    state.bookings = []
    initialize()
}

def updated() {
    log.debug "Updated with settings: ${settings}"
    unschedule()
    initialize()
}

def initialize() {
    if (state.bookings == null) {
        state.bookings = []
    }
    cleanupPastBookings()
    processNewBooking()
    scheduleBookings()
}

private void processNewBooking() {
    def start = bookingStartTime()
    def end = bookingEndTime()

    if (!bookedBy || !start || !end) {
        return
    }
    if (!end.after(start)) {
        log.warn "Ignoring booking from ${bookedBy}: end time is not after start time"
        return
    }
    if (end.time <= now()) {
        log.warn "Ignoring booking from ${bookedBy}: requested slot is in the past"
        return
    }

    def lengthMinutes = (end.time - start.time) / 60000
    if (minBookingMinutes && lengthMinutes < minBookingMinutes) {
        sendNotification("Sorry ${bookedBy}, bookings for \"${resourceName()}\" must be at least ${minBookingMinutes} minutes long.")
        return
    }
    if (maxBookingMinutes && lengthMinutes > maxBookingMinutes) {
        sendNotification("Sorry ${bookedBy}, bookings for \"${resourceName()}\" can't be longer than ${maxBookingMinutes} minutes.")
        return
    }

    def key = "${bookedBy}|${start.time}|${end.time}"
    if (state.bookings.find { it.key == key }) {
        // Already recorded this exact request; avoid re-adding it every time the page is saved.
        return
    }

    def conflict = state.bookings.find { start.time < it.end && end.time > it.start }
    if (conflict) {
        sendNotification("Sorry ${bookedBy}, \"${resourceName()}\" is already booked by ${conflict.bookedBy} from ${formatDateTime(conflict.start)} to ${formatDateTime(conflict.end)}.")
        return
    }

    state.bookings << [key: key, bookedBy: bookedBy, start: start.time, end: end.time]
    sendNotification("${bookedBy} booked \"${resourceName()}\" from ${formatDateTime(start.time)} to ${formatDateTime(end.time)}.")
}

private void scheduleBookings() {
    state.bookings.each { booking ->
        if (booking.start > now()) {
            runOnce(new Date(booking.start), "startBooking", [data: [bookingKey: booking.key], overwrite: false])
        }
        if (booking.end > now()) {
            runOnce(new Date(booking.end), "endBooking", [data: [bookingKey: booking.key], overwrite: false])
        }
    }
}

def startBooking(data) {
    def booking = state.bookings.find { it.key == data?.bookingKey }
    if (!booking) {
        return
    }
    log.debug "Booking starting: ${booking}"
    resourceDevice?.on()
    sendNotification("\"${resourceName()}\" is now in use by ${booking.bookedBy}.")
}

def endBooking(data) {
    def booking = state.bookings.find { it.key == data?.bookingKey }
    if (!booking) {
        return
    }
    log.debug "Booking ending: ${booking}"
    resourceDevice?.off()
    sendNotification("${booking.bookedBy}'s booking of \"${resourceName()}\" has ended.")
    state.bookings.removeAll { it.key == booking.key }
}

private void cleanupPastBookings() {
    state.bookings = state.bookings.findAll { it.end > now() }
}

private String upcomingBookingsSummary() {
    if (!state.bookings) {
        return "No upcoming bookings yet."
    }
    state.bookings.sort { it.start }
    state.bookings.collect { b ->
        "${formatDateTime(b.start)} - ${formatDateTime(b.end)}: ${b.bookedBy}"
    }.join("\n")
}

private Date bookingStartTime() {
    combineDateAndTime(bookingDate, startTime)
}

private Date bookingEndTime() {
    combineDateAndTime(bookingDate, endTime)
}

private Date combineDateAndTime(dateValue, timeValue) {
    if (!dateValue || !timeValue) {
        return null
    }
    def tz = location?.timeZone ?: TimeZone.getDefault()
    def day = Date.parse("yyyy-MM-dd", dateValue.toString().take(10))
    def time = timeToday(timeValue, tz)

    def dayCal = Calendar.getInstance(tz)
    dayCal.setTime(day)
    def timeCal = Calendar.getInstance(tz)
    timeCal.setTime(time)

    dayCal.set(Calendar.HOUR_OF_DAY, timeCal.get(Calendar.HOUR_OF_DAY))
    dayCal.set(Calendar.MINUTE, timeCal.get(Calendar.MINUTE))
    dayCal.set(Calendar.SECOND, 0)
    dayCal.set(Calendar.MILLISECOND, 0)
    return dayCal.getTime()
}

private String formatDateTime(time) {
    def date = (time instanceof Date) ? time : new Date(time as Long)
    date.format("EEE MMM d, h:mm a", location?.timeZone ?: TimeZone.getDefault())
}

private String resourceName() {
    app.label ?: app.name
}

private void sendNotification(String msg) {
    log.info msg
    if (!recipients) {
        return
    }
    if (location.contactBookEnabled) {
        sendNotificationToContacts(msg, recipients)
    } else {
        if (phone1) {
            sendSms(phone1, msg)
        }
        if (sendPush == "Yes") {
            sendPush(msg)
        }
    }
}
