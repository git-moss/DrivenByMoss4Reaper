-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

-- Compares the state of Java with the position of the play cursor
local function checkClips(from, to, ranges)
    play(from)
    local samples = 0
    while reaper.GetPlayPosition() < to do
        local position = reaper.GetPlayPosition()
        local first, second, isTrackPlaying = java(track(3) .. ".getSlotBank().getItem(0).isPlaying()", track(3) .. ".getSlotBank().getItem(1).isPlaying()", track(3) .. ".isPlaying()")
        local after = reaper.GetPlayPosition()
        check(not (first and second), "Both clips are playing at " .. position)
        equal(isTrackPlaying, first or second, "Track state at " .. position)
        for i, range in ipairs(ranges) do
            local isPlaying = i == 1 and first or i == 2 and second
            -- Ignore the time the update needs
            if position > range[1] + 0.25 and after < range[2] then check(isPlaying, "Clip " .. i .. " is not playing at " .. position) samples = samples + 1 end
            if after < range[1] or position > range[2] + 0.25 then check(not isPlaying, "Clip " .. i .. " is playing at " .. position) samples = samples + 1 end
        end
        wait(0.03)
    end
    reaper.OnStopButton()
    return samples
end

test("C1 C2", function()
    openProject()
    selectItem(3)
    local ranges = { { 2.5, 5.5 }, { 5.5, 9.5 } }
    local samples = checkClips(1.8, 3.2, ranges) + checkClips(4.8, 6.3, ranges) + checkClips(8.9, 10.3, ranges)
    log("Samples", samples)
    wait(0.5)
    equal(java(track(3) .. ".isPlaying()"), false, "Track state after stop")
end)

test("C3", function()
    openProject()
    local item = selectItem(3, 1)
    reaper.SetMediaItemInfo_Value(item, "D_LENGTH", 2)
    reaper.SetMediaItemInfo_Value(item, "D_POSITION", 3.2)
    reaper.UpdateArrange()
    reaper.Undo_OnStateChange("Move clip")
    wait(1)
    checkClips(2.4, 4, { { 3.2, 5.2 }, { 5.5, 9.5 } })
end)

local function prepareTransport(position)
    openProject()
    setGrid(0.25)
    -- Pixels per second, results in steps of 1/16 (slow) and 1 beat (fast)
    reaper.adjustZoom(100, 1, true, -1)
    reaper.SetEditCurPos(position, true, false)
    wait(1)
end

test("T1", function()
    for _, isSlow in ipairs({ false, true }) do
        local step = isSlow and 1 / 16 or 1
        local start = isSlow and 16 - 2 / 16 or 14
        prepareTransport(toTime(start))
        for _, isIncrease in ipairs({ true, false }) do
            for i = 1, 4 do
                transport("changePosition(" .. tostring(isIncrease) .. "," .. tostring(isSlow) .. ")") wait(0.3)
                equal(toQN(reaper.GetCursorPosition()), start + step * (isIncrease and i or 4 - i), "Position slow=" .. tostring(isSlow) .. " step " .. i, 0.001)
            end
        end
    end
end)

test("T2", function()
    prepareTransport(0)
    play(0)
    local before = toQN(reaper.GetPlayPosition())
    local calls = {}
    for i = 1, 10 do calls[i] = "model.getTransport().changePosition(true,false)" end
    java(table.unpack(calls))
    wait(0.5)
    local moved = toQN(reaper.GetPlayPosition()) - before
    log("Moved by", moved, "beats")
    check(moved > 9.4 and moved < 12.5, "Must be moved by 10 beats plus the played time but is " .. moved)
end)

local function getLoop() local from, to = reaper.GetSet_LoopTimeRange(false, true, 0, 0, false) return from, to end
local function setLoop(from, to) reaper.GetSet_LoopTimeRange(true, true, from, to, false) wait(0.5) end

test("T3", function()
    prepareTransport(0)
    setLoop(6, 8)
    transport("changeLoopStart(true,false)") wait(0.5)
    local from, to = getLoop()
    equal(from, 8, "Loop start", 0.001) equal(to, 12, "Loop end", 0.001)
end)

test("T4", function()
    prepareTransport(0)
    setGrid(1)
    setLoop(6, 8)
    transport("changeLoopStart(true,true)") wait(0.5)
    local from, to = getLoop()
    equal(from, 6.5, "Loop start", 0.001) equal(to, 9, "Loop end", 0.001)
    transport("changeLoopLength(true,true)") wait(0.5)
    from, to = getLoop()
    equal(from, 6.5, "Loop start after length", 0.001) equal(to, 10, "Loop end after length", 0.001)
end)

test("T5", function()
    prepareTransport(0)
    setLoop(6, 8)
    for i = 1, 6 do
        transport("changeLoopLength(false," .. tostring(i > 1) .. ")") wait(0.3)
        local from, to = getLoop()
        log("Loop", from, to)
        check(to >= from, "End is before start")
    end
end)

test("T5 slow", function()
    openProject()
    setGrid(0.25)
    reaper.GetSet_LoopTimeRange(true, true, 6, 8, false) wait(0.5)
    for i = 1, 6 do
        transport("changeLoopLength(false,true)") wait(0.3)
        local from, to = reaper.GetSet_LoopTimeRange(false, true, 0, 0, false)
        log("Loop", from, to)
        equal(from, 6, "Loop start", 0.001)
        equal(to, 6 + math.max(0, 4 - i) * 0.5, "Loop end", 0.001)
    end
end)

test("T6", function()
    openProject()
    local _, mediaTrack = selectItem(5)
    reaper.SetEditCurPos(7, false, false) wait(0.5)
    java(track(5) .. ".createClip(0,4)") wait(0.7)
    equal(reaper.CountTrackMediaItems(mediaTrack), 1, "Number of clips")
    local item = reaper.GetTrackMediaItem(mediaTrack, 0)
    local start = reaper.GetMediaItemInfo_Value(item, "D_POSITION")
    equal(start, 7, "Start", 0.001) equal(start + reaper.GetMediaItemInfo_Value(item, "D_LENGTH"), 10, "End", 0.001)
end)

test("T7", function()
    openProject()
    java("model.getProject().createScene()") wait(0.7)
    local count, _, regions = reaper.CountProjectMarkers(0)
    equal(regions, 3, "Number of regions")
    local _, _, from, to = reaper.EnumProjectMarkers(count - 1)
    equal(from, 7, "Start", 0.001) equal(to, 10, "End", 0.001)
end)

test("R1", function()
    openProject()
    local _, mediaTrack = selectItem(3)
    transport("play()") wait(0.7)
    equal(reaper.GetPlayState() & 1, 1, "Reaper is playing") equal(transport("isPlaying()"), true, "Java is playing")
    transport("stop()") wait(0.7)
    equal(reaper.GetPlayState(), 0, "Reaper is stopped") equal(transport("isPlaying()"), false, "Java is stopped")
    java(track(3) .. ".getVolumeParameter().setNormalizedValue(0.5)", track(3) .. ".getPanParameter().setNormalizedValue(0.25)", track(3) .. ".setMute(true)", track(3) .. ".setSolo(true)")
    wait(1)
    local volume, pan, mute, solo = java(track(3) .. ".getVolume()", track(3) .. ".getPan()", track(3) .. ".isMute()", track(3) .. ".isSolo()")
    local _, reaperVolume, reaperPan = reaper.GetTrackUIVolPan(mediaTrack)
    log("Volume", volume, "Reaper dB", 20 * math.log(reaperVolume, 10), "Pan", pan, "Reaper", reaperPan)
    equal(reaperPan, -0.5, "Pan", 0.01) equal(mute, true, "Java mute") equal(solo, true, "Java solo")
    equal(volume / 1023, 0.5, "Java volume", 0.01) equal(pan / 1023, 0.25, "Java pan", 0.01)
    equal(reaper.GetMediaTrackInfo_Value(mediaTrack, "B_MUTE"), 1, "Reaper mute")
    check(reaper.GetMediaTrackInfo_Value(mediaTrack, "I_SOLO") > 0, "Reaper solo")
end)

test("R4", function()
    prepareTransport(10)
    transport("setPosition(0)") wait(0.4)
    equal(reaper.GetCursorPosition(), 0, "Start", 0.001)
    setLoop(8, 12)
    transport("selectLoopStart()") wait(0.4)
    equal(reaper.GetCursorPosition(), 8, "Loop start", 0.001)
    transport("selectLoopEnd()") wait(0.4)
    equal(reaper.GetCursorPosition(), 12, "Loop end", 0.001)
end)
