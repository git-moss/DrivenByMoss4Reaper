-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

test("C4", function()
    openProject()
    local item, mediaTrack = selectItem(3, 1)
    local other = reaper.GetTrack(0, 4)
    local slot = track(3) .. ".getSlotBank().getItem(0)"
    -- Only record MIDI
    reaper.SetMediaTrackInfo_Value(mediaTrack, "I_RECINPUT", 4096 + (63 << 5))
    reaper.SetMediaTrackInfo_Value(mediaTrack, "I_RECMODE", 0)
    reaper.SetMediaTrackInfo_Value(mediaTrack, "I_RECMON", 0)
    for i = 0, reaper.CountTracks(0) - 1 do reaper.SetMediaTrackInfo_Value(reaper.GetTrack(0, i), "I_RECARM", 0) end
    reaper.SetMediaTrackInfo_Value(mediaTrack, "I_RECARM", 1)
    wait(0.7)
    local states = {}
    local function add(text)
        local isRecording, isPlaying, transportRecording = java(slot .. ".isRecording()", slot .. ".isPlaying()", "model.getTransport().isRecording()")
        log(text, "position", reaper.GetPlayPosition(), "slot recording", isRecording, "slot playing", isPlaying, "transport recording", transportRecording)
        states[text] = { isRecording, isPlaying, transportRecording }
    end
    add("Armed, stopped")
    play(2.7) wait(0.4)
    add("Armed, playing")
    reaper.OnStopButton() wait(0.4)
    reaper.SetEditCurPos(2.7, false, false) wait(0.2)
    -- Transport: Record
    reaper.Main_OnCommand(1013, 0)
    waitFor("Recording did not start", function() return reaper.GetPlayState() & 4 == 4 and reaper.GetPlayPosition() > 3.2 end)
    add("Recording")
    -- Transport: Stop (save all recorded media)
    reaper.Main_OnCommand(40667, 0) wait(0.7)
    add("Stopped")
    equal(states["Armed, stopped"][1], false, "Recording while stopped")
    equal(states["Armed, playing"][1], false, "Recording while playing")
    equal(states["Recording"][3], true, "Transport while recording")
    equal(states["Recording"][1], true, "Recording")
    equal(states["Stopped"][1], false, "Recording after stop")
end)
