-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

-- Edit a parameter during playback and check that the old automation is active again after the release
local function checkTouch(name, envelope, parameter)
    check(envelope, name .. ": No envelope")
    local function evaluate(time) return select(2, reaper.Envelope_Evaluate(envelope, time, 48000, 1)) end
    local old = {}
    for i = 0, 800 do old[i] = evaluate(i / 100) end
    local value = java(parameter .. ".getValue()") / 1023
    local target = value < 0.5 and 0.8 or 0.2

    play(0)
    waitFor("Playback did not start", function() return reaper.GetPlayPosition() > 1 end)
    java(parameter .. ".touchValue(true)")
    for i = 0, 9 do java(parameter .. ".setNormalizedValue(" .. (target + i * 0.002) .. ")") wait(0.05) end
    local changed = reaper.GetPlayPosition()
    java(parameter .. ".touchValue(false)")
    waitFor("Playback stopped", function() return reaper.GetPlayPosition() > changed + 2.2 end, 5)
    reaper.OnStopButton()
    wait(0.5)

    local function difference(time) return math.abs(evaluate(time) - old[math.floor(time * 100 + 0.5)]) end
    local range = 0
    for i = 0, 800 do range = math.max(range, math.abs(old[i]), math.abs(evaluate(i / 100))) end
    log(name, "written difference", difference(changed - 0.1), "difference after release", difference(changed + 1.5), "maximum", range)
    check(difference(changed - 0.1) > 0.02 * range, name .. ": No automation was written")
    check(difference(changed + 1.5) < 0.02 * range, name .. ": Old automation is not active after the release")
end

test("P1", function()
    openProject()
    local _, mediaTrack = selectItem(2)
    selectDevice(2)
    equal(java(DEVICE .. ".getName()"), "Device 2", "Selected device")
    checkTouch("Device parameter", reaper.GetFXEnvelope(mediaTrack, 1, 0, false), DEVICE .. ".getParameterBank().getItem(0)")
end)

test("P2", function()
    openProject()
    local _, mediaTrack = selectItem(3)
    reaper.SetTrackAutomationMode(mediaTrack, 2)
    local envelope = reaper.GetTrackSendInfo_Value(mediaTrack, 0, 0, "P_ENV:<VOLENV")
    log("Envelope type", type(envelope))
    if type(envelope) == "number" then envelope = nil end
    checkTouch("Send", envelope, track(3) .. ".getSendBank().getItem(0)")
end)

test("S1", function()
    openProject()
    local _, mediaTrack = selectItem(2)
    selectDevice(2)
    equal(java(DEVICE .. ".getName()"), "Device 2", "Selected device")
    local envelope = reaper.GetFXEnvelope(mediaTrack, 1, 0, false)
    local parameter = DEVICE .. ".getParameterBank().getItem(0)"
    local count, undo = reaper.CountEnvelopePoints(envelope), reaper.Undo_CanUndo2(0)
    play(0)
    java(parameter .. ".touchValue(true)") wait(0.5)
    java(parameter .. ".touchValue(false)") wait(0.5)
    reaper.OnStopButton() wait(0.3)
    equal(reaper.CountEnvelopePoints(envelope), count, "Envelope points")
    equal(reaper.Undo_CanUndo2(0), undo, "Undo")
end)

test("S2 instrument", function()
    openProject()
    local _, mediaTrack = selectItem(2)
    checkTouch("Instrument", reaper.GetFXEnvelope(mediaTrack, 0, 0, true), "model.getSpecificDevice(FIRST_INSTRUMENT).getParameterBank().getItem(0)")
end)

test("S3 volume", function()
    openProject()
    local _, mediaTrack = selectItem(3)
    reaper.SetTrackAutomationMode(mediaTrack, 2)
    -- Track: Toggle track volume envelope visible
    reaper.Main_OnCommand(40406, 0) wait(0.3)
    checkTouch("Volume", reaper.GetTrackEnvelopeByName(mediaTrack, "Volume"), track(3) .. ".getVolumeParameter()")
end)

test("S3 pan", function()
    openProject()
    local _, mediaTrack = selectItem(3)
    reaper.SetTrackAutomationMode(mediaTrack, 2)
    -- Track: Toggle track pan envelope visible
    reaper.Main_OnCommand(40407, 0) wait(0.3)
    checkTouch("Pan", reaper.GetTrackEnvelopeByName(mediaTrack, "Pan"), track(3) .. ".getPanParameter()")
end)

test("P3", function()
    openProject()
    local problems = {}
    for command, call in pairs({ [40549] = "isDeviceSectionVisible()", [40557] = "isSendSectionVisible()", [40910] = "isIoSectionVisible()" }) do
        for _ = 1, 2 do
            local before = java("model.getMixer()." .. call)
            local stateBefore = reaper.GetToggleCommandState(command)
            reaper.Main_OnCommand(command, 0) wait(0.5)
            local after = java("model.getMixer()." .. call)
            log(command, call, "Reaper", stateBefore, "->", reaper.GetToggleCommandState(command), "Java", before, "->", after)
            if before == after then table.insert(problems, command) end
        end
    end
    equal(#problems, 0, "States which did not change")
end)

test("S4 S5", function()
    openProject()
    local modes = { { 40076, true, false }, { 40253, false, true }, { 40252, false, false } }
    local old = 40252
    for _, mode in ipairs(modes) do if reaper.GetToggleCommandState(mode[1]) == 1 then old = mode[1] end end
    local ok, message = pcall(function()
        for _, mode in ipairs(modes) do
            reaper.Main_OnCommand(mode[1], 0) wait(0.5)
            local isIn, isOut = java("model.getTransport().isPunchInEnabled()", "model.getTransport().isPunchOutEnabled()")
            equal(isIn, mode[2], "Punch in for " .. mode[1]) equal(isOut, mode[3], "Punch out for " .. mode[1])
        end
        for _, set in ipairs({ { "setPunchIn(true)", 40076 }, { "setPunchIn(false)", 40252 }, { "setPunchOut(true)", 40253 }, { "setPunchOut(false)", 40252 } }) do
            transport(set[1]) wait(0.5)
            equal(reaper.GetToggleCommandState(set[2]), 1, "Record mode after " .. set[1])
        end
    end)
    reaper.Main_OnCommand(old, 0)
    check(ok, message)
end)

-- Save the project, open a fresh one and afterwards the saved one again
local function reloadProject(checkFresh)
    local _, file = reaper.EnumProjects(-1)
    reaper.Main_SaveProject(0, false) wait(0.5)
    openProject()
    checkFresh()
    reaper.Main_openProject("noprompt:" .. file) wait(2)
    equal(select(2, reaper.EnumProjects(-1)), file, "Opened project")
end


test("S9", function()
    openProject()
    reaper.SetMediaTrackInfo_Value(reaper.GetTrack(0, 0), "B_MUTE", 1) wait(2)
    equal(java(track(1) .. ".isMute()"), true, "Mute")
    equal(java(track(1) .. ".isActivated()"), true, "Activated")
end)

test("S10", function()
    openProject()
    java(track(1) .. ".setRecordQuantizationGrid(RES_1_16)") wait(1.5)
    equal(java(track(1) .. ".getRecordQuantizationGrid()"), "RES_1_16", "Value after change")
    reloadProject(function() wait(1) equal(java(track(1) .. ".getRecordQuantizationGrid()"), "RES_OFF", "Value in fresh project") end)
    equal(java(track(1) .. ".getRecordQuantizationGrid()"), "RES_1_16", "Value after loading")
end)

test("S7", function()
    openProject()
    java(track(1) .. ".setIsActivated(false)") wait(1.5)
    equal(java(track(1) .. ".isActivated()"), false, "State after deactivation")
    reloadProject(function() wait(1) equal(java(track(1) .. ".isActivated()"), true, "State in fresh project") end)
    equal(java(track(1) .. ".isActivated()"), false, "State after loading")
end)

test("S8", function()
    openProject()
    local mediaTrack = reaper.GetTrack(0, 0)
    local function state(text, activated, mute, reaperMute)
        wait(2)
        local isActivated, isMute = java(track(1) .. ".isActivated()", track(1) .. ".isMute()")
        equal(isActivated, activated, text .. ", activated")
        equal(isMute, mute, text .. ", mute")
        equal(reaper.GetMediaTrackInfo_Value(mediaTrack, "B_MUTE"), reaperMute, text .. ", Reaper mute")
    end
    java(track(1) .. ".setIsActivated(false)")
    state("Deactivated", false, true, 1)
    java(track(1) .. ".setMute(false)")
    state("Unmute while locked", false, true, 1)
    reaper.SetOnlyTrackSelected(mediaTrack)
    -- Track: Unlock track controls, Track: Unmute tracks
    reaper.Main_OnCommand(41313, 0)
    reaper.Main_OnCommand(40731, 0)
    state("Unlocked and unmuted", true, false, 0)
    local _, stored = reaper.GetSetMediaTrackInfo_String(mediaTrack, "P_EXT:DrivenByMoss_Inactive", "", false)
    equal(stored, "", "Stored marker")
    java(track(1) .. ".setMute(true)")
    state("Muted again", true, true, 1)
    java(track(1) .. ".setMute(false)")
    state("Unmuted again", true, false, 0)
end)

test("S6 S2 track", function()
    if not isInstalled("VST3i: Acid V (Arturia)") then skip("Acid V is not installed") end
    openProject(true)
    local _, mediaTrack = selectItem(6)
    wait(2)
    local function checkPreset()
        local _, name = reaper.TrackFX_GetPreset(mediaTrack, 0)
        local expected = name == "" and "none" or name:gsub("%.vstpreset$", ""):match("[^/\\]*$")
        log("Preset", name)
        equal(java(DEVICE .. ".getPresetName()"), expected, "Preset name")
    end
    checkPreset()
    reaper.TrackFX_NavigatePresets(mediaTrack, 0, 1) wait(2)
    checkPreset()

    reaper.SetTrackAutomationMode(mediaTrack, 2)
    local _, fx, parm = reaper.GetTCPFXParm(0, mediaTrack, 0)
    checkTouch("Track parameter", reaper.GetFXEnvelope(mediaTrack, fx, parm, true), "model.getCursorTrack().getParameterBank().getItem(0)")
end)

test("S2 project", function()
    if not isInstalled("VST3: Ozone 12 Maximizer (iZotope)") then skip("Ozone 12 Maximizer is not installed") end
    openProject(true)
    local master = reaper.GetMasterTrack(0)
    reaper.SetTrackAutomationMode(master, 2)
    local _, fx, parm = reaper.GetTCPFXParm(0, master, 0)
    checkTouch("Project parameter", reaper.GetFXEnvelope(master, fx, parm, true), "model.getProject().getParameterBank().getItem(0)")
end)

test("S2 crossfader", function()
    if not isInstalled("VST3: Ozone 12 Maximizer (iZotope)") then skip("Ozone 12 Maximizer is not installed") end
    openProject(true)
    local master = reaper.GetMasterTrack(0)
    reaper.SetTrackAutomationMode(master, 2)
    local _, fx, parm = reaper.GetTCPFXParm(0, master, 0)
    checkTouch("Crossfader", reaper.GetFXEnvelope(master, fx, parm, true), "model.getTransport().getCrossfadeParameter()")
    java("model.getTransport().getCrossfadeParameter().resetValue()") wait(0.7)
    equal(java("model.getTransport().getCrossfade()") / 1023, 0.5, "Value after reset", 0.01)
end)

test("S11", function()
    openProject()
    local _, mediaTrack = selectItem(5)
    local fx = reaper.TrackFX_AddByName(mediaTrack, "ReaEQ (Cockos)", false, -1)
    check(fx == 0, "Could not add ReaEQ")
    local function set(name, value) reaper.TrackFX_SetNamedConfigParm(mediaTrack, fx, "param.1." .. name, tostring(value)) end
    -- Returns the value and the range of the modulated value
    local function sample()
        local value, low, high = nil, 1, 0
        for _ = 1, 20 do
            local current, modulated = java(DEVICE .. ".getParameterBank().getItem(1).getValue()", DEVICE .. ".getParameterBank().getItem(1).getModulatedValue()")
            if value then equal(current, value, "Value must not change") end
            value = current
            low, high = math.min(low, modulated / 1023), math.max(high, modulated / 1023)
            wait(0.05)
        end
        log("Value", value / 1023, "modulated", low, "-", high)
        return value / 1023, low, high
    end

    reaper.TrackFX_SetParamNormalized(mediaTrack, fx, 1, 0.6) wait(1)
    local value, low, high = sample()
    equal(value, 0.6, "Not modulated, value", 0.01) equal(low, 0.6, "Not modulated, minimum", 0.01) equal(high, 0.6, "Not modulated, maximum", 0.01)

    -- The base value uses the range of the parameter, 0.4 is 0.6 if normalized
    set("lfo.active", 1) set("lfo.speed", 2) set("lfo.strength", 0.2) set("lfo.dir", 1) set("lfo.free", 1) set("mod.active", 1) set("mod.baseline", 0.4) wait(1)
    value, low, high = sample()
    equal(value, 0.6, "Modulated, value", 0.01)
    -- The strength of the LFO is added to the normalized value
    check(low > 0.59 and high < 0.81 and high - low > 0.05, "Modulated value has the wrong range")

    java(DEVICE .. ".getParameterBank().getItem(1).setNormalizedValue(0.3)") wait(0.7)
    value, low, high = sample()
    equal(value, 0.3, "Changed, value", 0.01)
    check(low > 0.29 and high < 0.51 and high - low > 0.05, "Modulated value has the wrong range after the change")

    set("lfo.active", 0) set("mod.active", 0) wait(1)
    value, low, high = sample()
    equal(low, value, "Modulation off, minimum", 0.01) equal(high, value, "Modulation off, maximum", 0.01)
end)
