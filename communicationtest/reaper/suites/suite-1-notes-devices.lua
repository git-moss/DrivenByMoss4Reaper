-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

local function countNotes(item, pitch, from, to)
    local count = 0
    for _, note in ipairs(getNotes(item)) do
        if note.pitch == pitch and note.start >= from and note.start < to then count = count + 1 end
    end
    return count
end


test("N1", function()
    openProject()
    local item = selectItem(1, 1)
    java(CLIP .. ".setStepLength(0.25)")
    waitFor("Late note is not displayed", function() return java(CLIP .. ".getStep(pos(0,0,60)).getState()") == "START" end)
    local count = #getNotes(item)
    equal(countNotes(item, 60, 0, 0.25), 1, "Notes in step before")

    java(CLIP .. ".toggleStep(pos(0,0,60),100)")
    wait(0.5)
    equal(countNotes(item, 60, 0, 0.25), 0, "Notes in step after toggle")
    equal(#getNotes(item), count - 1, "All notes after toggle")
    equal(java(CLIP .. ".getStep(pos(0,0,60)).getState()"), "OFF", "Displayed state")
end)

test("N2", function()
    local item, notes = openClip(1)
    local start = 0.25 + 45 / 960
    local step = "pos(0,1,62)"
    java(CLIP .. ".updateStepVelocity(" .. step .. ",0.5)") wait(0.5)
    local note = hasNote(getNotes(item), 62, start)
    check(note, "Start was changed by velocity")
    equal(note.velocity, 63, "Velocity") equal(note.length, 150 / 960, "Length after velocity", TICK)
    java(CLIP .. ".updateStepDuration(" .. step .. ",0.5)") wait(0.5)
    note = hasNote(getNotes(item), 62, start)
    check(note, "Start was changed by length")
    equal(note.length, 0.5, "Length", TICK) equal(note.velocity, 63, "Velocity after length")
    java(CLIP .. ".updateStepMuteState(" .. step .. ",true)") wait(0.5)
    note = hasNote(getNotes(item), 62, start)
    check(note, "Start was changed by mute")
    equal(note.muted, true, "Mute")
    equal(#getNotes(item), #notes, "Number of notes")
end)

test("N3", function()
    local item, notes = openClip(1)
    java(CLIP .. ".moveStepY(pos(0,3,64),66)") wait(0.5)
    local new = getNotes(item)
    check(hasNote(new, 66, 0.75 + 40 / 960, 160 / 960), "Moved note not found: " .. describe(new))
    check(not hasNote(new, 64, 0.75 + 40 / 960), "Old note still present")
    equal(#new, #notes, "Number of notes")
end)

test("N4", function()
    local item, notes = openClip(1)
    java(CLIP .. ".toggleStep(pos(0,2,65),100)") wait(0.5)
    local new = getNotes(item)
    equal(#new, #notes - 2, "Number of notes")
    for _, note in ipairs(new) do check(note.pitch ~= 65, "Note still present") end
end)

test("N5", function()
    local item, notes = openClip(1)
    java(CLIP .. ".toggleStep(pos(0,6,67),100)") wait(0.5)
    local new = getNotes(item)
    equal(#new, #notes - 1, "Number of notes")
    check(hasNote(new, 67, 1.75), "Note of the next step was deleted")
end)

test("N6", function()
    local item, notes = openClip(2, 1 / 3)
    for _, note in ipairs(notes) do java(string.format("%s.toggleStep(pos(0,%d,%d),100)", CLIP, math.floor(note.start * 3 + 0.5), note.pitch)) end
    wait(0.5)
    equal(#getNotes(item), 0, "Notes after deleting all")
    for i = 0, 11 do java(string.format("%s.toggleStep(pos(0,%d,60),100)", CLIP, i)) end
    wait(0.5)
    local new = getNotes(item)
    equal(#new, 12, "Notes after setting all")
    for i = 0, 11 do check(hasNote(new, 60, i / 3, 1 / 3), "Note " .. i .. " missing: " .. describe(new)) end
    for i = 0, 11 do java(string.format("%s.toggleStep(pos(0,%d,60),100)", CLIP, i)) end
    wait(0.5)
    equal(#getNotes(item), 0, "Notes after deleting all again")
end)

test("N7", function()
    for _, amount in ipairs({ 0.5, 1 }) do
        local item, notes = openClip(3)
        setGrid(0.25)
        java(CLIP .. ".quantize(" .. string.format("%.1f", amount) .. ")") wait(0.5)
        local expected = {}
        for _, note in ipairs(notes) do
            local new = setNumber(note, note.start + (math.floor(note.start + 0.5) - note.start) * amount)
            local isCovered = false
            -- Only the longest note with the same pitch and start is kept
            for i = #expected, 1, -1 do
                local other = expected[i]
                if other.pitch == new.pitch and math.abs(other.start - new.start) < TICK then
                    if other.length >= new.length then isCovered = true else table.remove(expected, i) end
                end
            end
            if not isCovered then table.insert(expected, new) end
        end
        log("Amount", amount, describe(getNotes(item)))
        checkNotes(getNotes(item), expected, "Amount " .. amount)
        check(not reaper.MIDIEditor_GetActive(), "MIDI editor was opened")
    end
end)

test("P4", function()
    openProject()
    check(not reaper.MIDIEditor_GetActive(), "Please close the MIDI editor")
    local item = selectItem(1, 4)
    reaper.GetSetProjectGrid(0, true, 0.125, 1, 1)
    -- Options: Toggle snapping
    local isSnapping = reaper.GetToggleCommandState(1157) == 1
    if not isSnapping then reaper.Main_OnCommand(1157, 0) end

    local ok, message = pcall(function()
        java(CLIP .. ".quantize(1.0)")
        wait(0.5)
        for i, note in ipairs(getNotes(item)) do
            local grid = reaper.SnapToGrid(0, note.time)
            log("Note", i, "at beat", note.start, "Reaper grid", reaper.TimeMap2_timeToQN(0, grid) - 24)
            equal(note.time, grid, "Position of note " .. i, 0.002)
        end
    end)

    if not isSnapping then reaper.Main_OnCommand(1157, 0) end
    check(ok, message)
end)

test("N8", function()
    local item, notes = openClip(3)
    -- View: Open in built-in MIDI editor
    reaper.Main_OnCommand(40153, 0)
    wait(1)
    local editor = reaper.MIDIEditor_GetActive()
    check(editor, "MIDI editor not opened")
    local ok, message = pcall(function()
        -- Grid: Set to 1/16
        reaper.MIDIEditor_OnCommand(editor, 40192)
        setGrid(0.5)
        wait(0.3)
        local grid, swing = reaper.MIDI_GetGrid(reaper.GetActiveTake(item))
        local _, division = reaper.GetSetProjectGrid(0, false)
        log("MIDI editor grid", grid, "swing", swing, "arranger grid", division * 4)
        check(math.abs(grid - division * 4) > 0.01, "Both grids are identical")
        java(CLIP .. ".quantize(1.0)") wait(0.5)
        local expected = {}
        for i, note in ipairs(notes) do expected[i] = setNumber(note, math.floor(note.start / grid + 0.5) * grid) end
        checkNotes(getNotes(item), expected, "MIDI editor grid")
    end)
    -- File: Close window
    reaper.MIDIEditor_OnCommand(editor, 2)
    wait(0.3)
    check(ok, message)
end)

test("N9", function()
    local item, notes = openClip(6)
    setGrid(0.25)
    java(CLIP .. ".quantize(1.0)") wait(0.5)
    local expected = {}
    for i, note in ipairs(notes) do
        local bar = math.floor(note.start / 3.5) * 3.5
        local best
        for _, line in ipairs({ 0, 1, 2, 3, 3.5 }) do
            if not best or math.abs(bar + line - note.start) < math.abs(best - note.start) then best = bar + line end
        end
        expected[i] = setNumber(note, best)
    end
    checkNotes(getNotes(item), expected, "7/8")
end)

test("N10", function()
    local item, notes = openClip(3)
    local second = reaper.GetTrackMediaItem(reaper.GetTrack(0, 0), 3)
    reaper.SetMediaItemSelected(second, true)
    local secondNotes = getNotes(second)
    setGrid(0.25)
    java(CLIP .. ".quantize(1.0)") wait(0.5)
    check(describe(getNotes(item)) ~= describe(notes), "First clip was not quantized")
    checkNotes(getNotes(second), secondNotes, "Second clip")
end)

test("N11", function()
    local changes = { "toggleStep(pos(0,0,60),100)", "updateStepVelocity(pos(0,1,62),0.5)", "moveStepY(pos(0,3,64),66)", "quantize(1.0)" }
    for _, change in ipairs(changes) do
        local item, notes = openClip(1)
        setGrid(0.25)
        java(CLIP .. "." .. change) wait(0.5)
        local text = reaper.Undo_CanUndo2(0)
        check(reaper.Undo_DoUndo2(0) ~= 0, change .. ": No undo")
        wait(0.3)
        item = reaper.GetTrackMediaItem(reaper.GetTrack(0, 0), 0)
        local new = getNotes(item)
        checkNotes(new, notes, "Undo '" .. tostring(text) .. "'")
        for i, note in ipairs(new) do equal(note.velocity, notes[i].velocity, "Velocity after undo of " .. change) end
    end
end)


local function getDevices(mediaTrack)
    local names = {}
    for i = 0, reaper.TrackFX_GetCount(mediaTrack) - 1 do names[i + 1] = select(2, reaper.TrackFX_GetFXName(mediaTrack, i)) end
    return table.concat(names, ",")
end

local function getDeviceName() return java(DEVICE .. ".getName()") end

test("D2", function()
    openProject()
    local _, empty = selectItem(5)
    for _ = 1, 2 do java("model.getCursorTrack().addEqualizerDevice()") wait(0.7) end
    log("Empty track:", getDevices(empty))
    equal(reaper.TrackFX_GetCount(empty), 1, "Devices on empty track")
    local _, full = selectItem(2)
    -- The 2nd time the existing one must be selected
    for i = 1, 2 do
        selectDevice(2)
        java("model.getCursorTrack().addEqualizerDevice()") wait(1)
        equal(reaper.TrackFX_GetCount(full), 11, "Devices on full track, call " .. i)
        equal(java(DEVICE .. ".getPosition()"), 10, "Position of selected device, call " .. i)
    end
    log("Device track:", getDevices(full))
end)

test("D7", function()
    openProject()
    local _, empty = selectItem(5)
    java("model.getCursorTrack().addEqualizerDevice()") wait(0.7)
    log("Undo text:", reaper.Undo_CanUndo2(0))
    reaper.Undo_DoUndo2(0) wait(0.5)
    equal(reaper.TrackFX_GetCount(reaper.GetTrack(0, 4)), 0, "Devices after undo")
end)

test("D5", function()
    openProject()
    local _, mediaTrack = selectItem(2)
    local before = getDevices(mediaTrack)
    selectDevice(8)
    java(DEVICE .. ".swapWithNext()") wait(1)
    log("After next:", getDevices(mediaTrack))
    check(getDevices(mediaTrack):find("Device 9,Device 8,Device 10", 1, true), "Device was not moved to the right")
    equal(getDeviceName(), "Device 8", "Selected device after moving right")
    java(DEVICE .. ".swapWithPrevious()") wait(1)
    equal(getDevices(mediaTrack), before, "Order after moving back")
    equal(getDeviceName(), "Device 8", "Selected device after moving left")
end)

test("D6", function()
    openProject()
    local _, mediaTrack = selectItem(2)
    local before = getDevices(mediaTrack)
    selectDevice(1)
    local first = getDeviceName()
    java(DEVICE .. ".swapWithPrevious()") wait(0.7)
    equal(getDevices(mediaTrack), before, "Order after moving first device")
    equal(getDeviceName(), first, "Selection after moving first device")
    selectDevice(8)
    for _ = 1, 2 do java(DEVICE .. ".selectNext()") wait(0.7) end
    equal(getDeviceName(), "Device 10", "Last device")
    java(DEVICE .. ".swapWithNext()") wait(0.7)
    equal(getDevices(mediaTrack), before, "Order after moving last device")
    equal(getDeviceName(), "Device 10", "Selection after moving last device")
end)


test("D8", function()
    openProject()
    local first, second = reaper.GetTrack(0, 1), reaper.GetTrack(0, 2)
    for _ = 1, 3 do reaper.TrackFX_AddByName(second, "ReaEQ (Cockos)", false, -1) end
    equal(reaper.TrackFX_GetCount(second), 3, "Devices on track 3")
    local function checkSelection(trackNumber, position, message)
        selectItem(trackNumber)
        wait(0.7)
        equal(java(DEVICE .. ".getPosition()"), position, message)
    end
    selectItem(2)
    selectDevice(10)
    checkSelection(3, 0, "Track without selected device")
    selectDevice(3)
    checkSelection(2, 9, "First track selected again")
    checkSelection(3, 2, "Second track selected again")
    reaper.TrackFX_CopyToTrack(first, 9, first, 0, true)
    checkSelection(2, 0, "Selected device was moved in Reaper")
end)


-- Create the devices 'E1, Container (E2, Container (), E4), E5' on the 5th track
local function createContainers()
    openProject()
    local _, mediaTrack = selectItem(5)
    local function getConfig(address, name) return tonumber((select(2, reaper.TrackFX_GetNamedConfigParm(mediaTrack, address, name)))) end
    local function add(name, container, position)
        local isContainer = name == "Container"
        local index = reaper.TrackFX_AddByName(mediaTrack, isContainer and name or "ReaEQ (Cockos)", false, -1)
        check(index >= 0, "Could not add " .. name)
        if not isContainer then reaper.TrackFX_SetNamedConfigParm(mediaTrack, index, "renamed_name", name) end
        if container then reaper.TrackFX_CopyToTrack(mediaTrack, index, mediaTrack, 0x2000000 + container + 1 + position * (reaper.TrackFX_GetCount(mediaTrack) + 1), true) end
    end
    add("E1") add("Container") add("E2", 1, 1) add("Container", 1, 2) add("E4", 1, 3)
    add("E5")
    wait(1)
    local function getItems(container)
        local names = {}
        for i = 0, getConfig(container, "container_count") - 1 do
            names[i + 1] = select(2, reaper.TrackFX_GetFXName(mediaTrack, getConfig(container, "container_item." .. i)))
        end
        return table.concat(names, ",")
    end
    equal(getItems(1), "E2,Container,E4", "Devices in container")
    return mediaTrack, getItems, getConfig
end

local function enterContainer() java(DEVICE .. '.selectSlotChain("FX")') wait(1) end
local function leaveContainer() java(DEVICE .. ".selectParent()") wait(1) end

local function checkDevice(name, position, isNested, message)
    local currentName, currentPosition, nested = java(DEVICE .. ".getName()", DEVICE .. ".getPosition()", DEVICE .. ".isNested()")
    equal(currentName, name, message .. ", name") equal(currentPosition, position, message .. ", position") equal(nested, isNested, message .. ", nested")
end

test("D9", function()
    local mediaTrack, _, getConfig = createContainers()
    selectDevice(1)
    checkDevice("E1", 0, false, "First device")
    equal(java(DEVICE .. ".hasSlots()"), false, "First device is a container")
    enterContainer()
    checkDevice("E1", 0, false, "Enter a normal device")
    selectDevice(2)
    equal(java(DEVICE .. ".hasSlots()"), true, "Second device is a container")
    enterContainer()
    checkDevice("E2", 0, true, "Container entered")
    java(DEVICE .. ".getParameterBank().getItem(0).setNormalizedValue(0.25)") wait(0.5)
    equal(reaper.TrackFX_GetParamNormalized(mediaTrack, getConfig(1, "container_item.0"), 0), 0.25, "Parameter", 0.01)
    java(DEVICE .. ".toggleEnabledState()") wait(0.5)
    equal(reaper.TrackFX_GetEnabled(mediaTrack, getConfig(1, "container_item.0")), false, "Bypass")
    for _ = 1, 3 do java(DEVICE .. ".selectNext()") wait(0.7) end
    checkDevice("E4", 2, true, "Last device in container")
    selectItem(3) wait(0.7)
    selectItem(5) wait(1)
    checkDevice("E4", 2, true, "Track selected again")
    leaveContainer()
    checkDevice("Container", 1, false, "Container left")
end)

test("D10", function()
    local _, getItems = createContainers()
    selectDevice(2)
    enterContainer()
    java(DEVICE .. ".swapWithNext()") wait(1)
    equal(getItems(1), "Container,E2,E4", "Devices after moving right")
    checkDevice("E2", 1, true, "Moved right")
    java(DEVICE .. ".swapWithPrevious()") wait(1)
    equal(getItems(1), "E2,Container,E4", "Devices after moving left")
    checkDevice("E2", 0, true, "Moved left")
    java(DEVICE .. ".duplicate()") wait(1)
    equal(getItems(1), "E2,E2,Container,E4", "Devices after duplicate")
    java(DEVICE .. ".remove()") wait(1)
    equal(getItems(1), "E2,Container,E4", "Devices after remove")
    for _ = 1, 3 do java(DEVICE .. ".remove()") wait(1) end
    equal(getItems(1), "", "Devices after removing all")
    checkDevice("Container", 1, false, "Empty container left")
    enterContainer()
    checkDevice("Container", 1, false, "Enter an empty container")
end)

test("D11", function()
    local mediaTrack, _, getConfig = createContainers()
    -- Fill the inner container
    local index = reaper.TrackFX_AddByName(mediaTrack, "ReaEQ (Cockos)", false, -1)
    reaper.TrackFX_SetNamedConfigParm(mediaTrack, index, "renamed_name", "E3")
    local inner = getConfig(1, "container_item.1")
    reaper.TrackFX_CopyToTrack(mediaTrack, index, mediaTrack, inner + (reaper.TrackFX_GetCount(mediaTrack) + 1) * (getConfig(1, "container_count") + 1), true)
    wait(0.7)
    selectDevice(2)
    enterContainer()
    selectDevice(2)
    enterContainer()
    checkDevice("E3", 0, true, "Inner container")
    -- Changes all addresses
    reaper.TrackFX_AddByName(mediaTrack, "ReaEQ (Cockos)", false, -1000) wait(1)
    checkDevice("E3", 0, true, "Device added in front")
    java(DEVICE .. ".getParameterBank().getItem(0).setNormalizedValue(0.25)") wait(0.5)
    equal(reaper.TrackFX_GetParamNormalized(mediaTrack, getConfig(getConfig(2, "container_item.1"), "container_item.0"), 0), 0.25, "Parameter", 0.01)
    leaveContainer()
    checkDevice("Container", 1, true, "Inner container left")
    leaveContainer()
    checkDevice("Container", 2, false, "Outer container left")
end)
