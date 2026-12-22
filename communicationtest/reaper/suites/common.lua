-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

-- Functions and constants which are used by several suites

CLIP    = "model.getNoteClip(32,128)"
DEVICE  = "model.getCursorDevice()"
TICK    = 1.1 / 960
QUARTER = "0.25"


function track(number) return "model.getTrackBank().getItem(" .. (number - 1) .. ")" end
function transport(call) return java("model.getTransport()." .. call) end
function toQN(time) return reaper.TimeMap2_timeToQN(0, time) end
function toTime(qn) return reaper.TimeMap2_QNToTime(0, qn) end
function setGrid(division) reaper.GetSetProjectGrid(0, true, division, 0, 0) end


function hasNote(notes, pitch, start, length, tolerance)
    for _, note in ipairs(notes) do
        if note.pitch == pitch and math.abs(note.start - start) <= (tolerance or TICK) and (not length or math.abs(note.length - length) <= 2 * TICK) then return note end
    end
    return nil
end


function describe(notes)
    local texts = {}
    for i, note in ipairs(notes) do texts[i] = string.format("%d@%.3f+%.3f", note.pitch, note.start, note.length) end
    return table.concat(texts, " ")
end


function checkNotes(notes, expected, message)
    equal(#notes, #expected, message .. ", number of notes")
    for _, note in ipairs(expected) do
        check(hasNote(notes, note.pitch, note.start, note.length), string.format("%s: note %d@%.3f+%.3f not found in: %s", message, note.pitch, note.start, note.length, describe(notes)))
    end
end


-- Open the project and select a clip on the first track
function openClip(itemNumber, stepLength)
    openProject()
    check(not reaper.MIDIEditor_GetActive(), "Please close the MIDI editor")
    local item = selectItem(1, itemNumber)
    java(CLIP .. ".setStepLength(" .. (stepLength or QUARTER) .. ")")
    wait(0.5)
    return item, getNotes(item)
end


function setNumber(note, newStart) return { pitch = note.pitch, start = newStart, length = note.length } end


function play(from) reaper.SetEditCurPos(from, false, false) wait(0.2) reaper.OnPlayButton() waitFor("Playback did not start", function() return reaper.GetPlayState() & 1 == 1 and reaper.GetPlayPosition() > from + 0.05 end) end


-- Select a device of the selected track, the number is 1-based. The device bank might display another page
function selectDevice(number)
    local position = number - 1
    local function getPosition() return java(DEVICE .. ".getPosition()") end
    local function getPage(pos) return math.floor(pos / 8) end
    for _ = 1, 10 do
        local current = getPosition()
        if getPage(current) == getPage(position) then break end
        java(DEVICE .. ".getDeviceBank()." .. (getPage(current) > getPage(position) and "selectPreviousPage()" or "selectNextPage()"))
        waitFor("Device page did not change", function() return getPosition() ~= current end)
    end
    java(DEVICE .. ".getDeviceBank().getItem(" .. position % 8 .. ").select()")
    waitFor("Device " .. number .. " not selected", function() return getPosition() == position end)
    -- The parameters are updated later
    wait(0.7)
end
