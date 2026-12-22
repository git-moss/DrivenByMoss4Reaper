-- Written by Jürgen Moßgraber - mossgrabers.de
-- (c) 2026
-- Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

-- Runs the communication tests of DrivenByMoss4Reaper. Must be located in the folder of the test project.
-- Press R to execute all files 'suite-*.lua' in the sub-folder 'suites'. Files which are put into the sub-folder
-- 'Exchange' are executed immediately. The results are written to 'result-*.txt' in the sub-folder 'Exchange'.
-- The file 'suites/common.lua' contains the functions which are used by several suites.
--
-- Safety: Only works on copies of the test project in the sub-folder 'Work', which are opened in their own
-- project tab. Projects in other tabs are never touched.

local TEMPLATE_NAME = "DrivenByMoss4Reaper-Test.RPP"
local MARKER_NAME   = "DrivenByMoss4Reaper-CommunicationTest.txt"
local SEP           = package.config:sub(1, 1)

local folder        = select(2, reaper.get_action_context()):match("^(.*)[\\/]")
local exchange      = folder .. SEP .. "Exchange"
local work          = folder .. SEP .. "Work"
local suites        = folder .. SEP .. "suites"
local markerFile    = reaper.GetResourcePath() .. SEP .. MARKER_NAME

local status        = "Starting..."
local requestCount  = 0
local projectCount  = 0
local results       = nil
local running       = nil
local queue         = {}
local summary       = ""
local counts        = { PASS = 0, FAIL = 0, SKIP = 0 }


local function readFile(name)
    local file = io.open(name, "rb")
    if not file then return nil end
    local content = file:read("a")
    file:close()
    return content
end


-- The reader must never see a partly written file
local function writeFile(name, content)
    os.remove(name)
    local file = assert(io.open(name .. ".tmp", "wb"))
    file:write(content)
    file:close()
    assert(os.rename(name .. ".tmp", name))
end


local function flushResults()
    if results then writeFile(results.file, table.concat(results.lines, "\n") .. "\n") end
end


local function addResult(state, id, message)
    counts[state] = counts[state] + 1
    summary = string.format("%d passed, %d failed, %d skipped", counts.PASS, counts.FAIL, counts.SKIP)
    local text = message and "\t" .. tostring(message):gsub("[\r\n]", " ") or ""
    table.insert(results.lines, state .. "\t" .. id .. text)
    flushResults()
end


--------------------------------------------------------------------------------
-- Functions which can be used in the tests

local api = setmetatable({}, { __index = _G })


function api.log(...)
    local texts = {}
    for i = 1, select("#", ...) do texts[i] = tostring((select(i, ...))) end
    table.insert(results.lines, "INFO\t" .. table.concat(texts, " "):gsub("[\r\n]", " "))
    flushResults()
end


function api.wait(seconds)
    local endTime = reaper.time_precise() + seconds
    repeat coroutine.yield() until reaper.time_precise() >= endTime
end


-- Wait until the function returns a value which is not false or nil
function api.waitFor(what, func, timeout)
    local endTime = reaper.time_precise() + (timeout or 3)
    while true do
        local value = func()
        if value then return value end
        if reaper.time_precise() > endTime then error("Timeout: " .. what, 0) end
        coroutine.yield()
    end
end


function api.check(condition, message)
    if not condition then error(message, 0) end
end


function api.equal(actual, expected, message, tolerance)
    local same
    if tolerance then
        same = type(actual) == "number" and math.abs(actual - expected) <= tolerance
    else
        same = actual == expected
    end
    if not same then error(message .. ": is " .. tostring(actual) .. " but must be " .. tostring(expected), 0) end
end


local function isTestProject()
    local _, name = reaper.EnumProjects(-1)
    return name:sub(1, #work + 1):lower() == (work .. SEP):lower()
end


-- Call methods on the model of the test controller, returns one value for each command
function api.java(...)
    if not isTestProject() then error("The test project is not the active project.", 0) end

    requestCount = requestCount + 1
    local id = string.format("%d-%05d.txt", os.time(), requestCount)
    local requestFile = exchange .. SEP .. "request-" .. id
    local responseFile = exchange .. SEP .. "response-" .. id
    writeFile(requestFile, table.concat({ ... }, "\n") .. "\n")
    local ok, response = pcall(api.waitFor, "No answer from the test controller", function() return readFile(responseFile) end, 5)
    os.remove(responseFile)
    if not ok then
        -- Must not be executed later
        os.remove(requestFile)
        error(response, 0)
    end

    local values, count = {}, 0
    for line in response:gmatch("[^\r\n]+") do
        local state, text = line:match("^(%u+)\t(.*)$")
        if state ~= "OK" then error("Java: " .. tostring(text), 0) end
        count = count + 1
        if text == "true" or text == "false" then
            values[count] = text == "true"
        elseif text == "null" then
            values[count] = nil
        else
            values[count] = tonumber(text) or text
        end
    end
    return table.unpack(values, 1, count)
end


-- Loading the VST3 plugins takes a lot of time, therefore remove them if they are not needed
local function removePlugins(content)
    local output, block, depth = {}, nil, 0
    for line in content:gmatch("([^\n]*)\n") do
        local text = line:match("^%s*(.-)%s*$")
        if not block and (text:find("^<FXCHAIN$") or text:find("^<MASTERFXLIST$")) then block, depth = {}, 0 end
        if block then
            table.insert(block, line)
            if text:sub(1, 1) == "<" then depth = depth + 1 elseif text == ">" then depth = depth - 1 end
            if depth == 0 then
                local isVST3 = false
                for _, l in ipairs(block) do isVST3 = isVST3 or l:find('<VST "VST3', 1, true) ~= nil end
                if not isVST3 then for _, l in ipairs(block) do table.insert(output, l) end end
                block = nil
            end
        else
            table.insert(output, line)
        end
    end
    return table.concat(output, "\n") .. "\n"
end


-- Open a fresh copy of the test project
function api.openProject(withPlugins)
    reaper.OnStopButton()
    if not isTestProject() then
        -- New project tab (ignore default template)
        reaper.Main_OnCommand(41929, 0)
        local _, name = reaper.EnumProjects(-1)
        if name ~= "" then error("Could not create a new project tab.", 0) end
    end

    local content = assert(readFile(folder .. SEP .. TEMPLATE_NAME), "Test project not found.")
    if not withPlugins then content = removePlugins(content) end
    projectCount = projectCount + 1
    local file = work .. SEP .. string.format("Test-%d-%03d.RPP", os.time(), projectCount)
    writeFile(file, content)
    reaper.Main_openProject("noprompt:" .. file)
    api.waitFor("Project not opened", isTestProject, 30)
    api.wait(1)
    api.waitFor("Test controller did not receive the project", function() return api.java("model.getTrackBank().getItem(0).getName()") == "1 Notes (N1-N11, P4, P5)" end, 10)
end


-- Select a track and optionally one of its media items, both are 1-based
function api.selectItem(trackNumber, itemNumber)
    local track = reaper.GetTrack(0, trackNumber - 1)
    reaper.SetOnlyTrackSelected(track)
    reaper.SelectAllMediaItems(0, false)
    local item
    if itemNumber then
        item = reaper.GetTrackMediaItem(track, itemNumber - 1)
        reaper.SetMediaItemSelected(item, true)
    end
    reaper.UpdateArrange()
    api.wait(0.5)
    return item, track
end


-- Get all notes of a media item, positions are in quarter notes relative to the start of the item
function api.getNotes(item)
    local take = reaper.GetActiveTake(item)
    local itemStart = reaper.TimeMap2_timeToQN(0, reaper.GetMediaItemInfo_Value(item, "D_POSITION"))
    local _, count = reaper.MIDI_CountEvts(take)
    local notes = {}
    for i = 0, count - 1 do
        local _, _, muted, startPPQ, endPPQ, channel, pitch, velocity = reaper.MIDI_GetNote(take, i)
        local startQN = reaper.MIDI_GetProjQNFromPPQPos(take, startPPQ)
        local endQN = reaper.MIDI_GetProjQNFromPPQPos(take, endPPQ)
        notes[i + 1] = { start = startQN - itemStart, length = endQN - startQN, time = reaper.MIDI_GetProjTimeFromPPQPos(take, startPPQ), channel = channel, pitch = pitch, velocity = velocity, muted = muted }
    end
    return notes
end


function api.test(id, func)
    status = "Running " .. id
    local ok, message = pcall(func)
    reaper.OnStopButton()
    if ok then
        addResult("PASS", id)
    elseif type(message) == "table" and message.skip then
        addResult("SKIP", id, message.skip)
    else
        addResult("FAIL", id, message)
    end
end


-- Do not execute the rest of the current test
function api.skip(message)
    error({ skip = message }, 0)
end


-- Test if a plugin is installed, the name must be identical to the one in the FX browser
function api.isInstalled(pluginName)
    local index = 0
    while true do
        local ok, name = reaper.EnumInstalledFX(index)
        if not ok then return false end
        if name == pluginName then return true end
        index = index + 1
    end
end


--------------------------------------------------------------------------------
-- Main loop

local function removeFiles(path, pattern, keep)
    reaper.EnumerateFiles(path, -1)
    local files, index = {}, 0
    while true do
        local name = reaper.EnumerateFiles(path, index)
        if not name then break end
        local file = path .. SEP .. name
        if name:find(pattern) and not (keep and keep[file]) then table.insert(files, file) end
        index = index + 1
    end
    for _, file in ipairs(files) do os.remove(file) end
end


-- Remove messages of a previous run, otherwise they would be executed now
local function removeOldMessages()
    removeFiles(exchange, "^request%-")
    removeFiles(exchange, "^response%-")
end


-- Remove the copies of the test project of previous runs, except if they are still open
local function removeOldProjects()
    local openProjects, index = {}, 0
    while true do
        local project, file = reaper.EnumProjects(index)
        if not project then break end
        openProjects[file] = true
        index = index + 1
    end
    removeFiles(work, "^Test%-%d+%-%d+%.RPP$", openProjects)
    removeFiles(work .. SEP .. "Backups", "^Test%-%d+%-%d+%-.*%.rpp%-bak$")
end


local function getSuites(path)
    reaper.EnumerateFiles(path, -1)
    local names, index = {}, 0
    while true do
        local name = reaper.EnumerateFiles(path, index)
        if not name then break end
        if name:find("^suite%-.*%.lua$") then table.insert(names, name) end
        index = index + 1
    end
    table.sort(names)
    return names
end


local function startSuite(name, content)
    results = { file = exchange .. SEP .. name:gsub("^suite", "result"):gsub("%.lua$", ".txt"), lines = {} }
    api.log("Reaper " .. reaper.GetAppVersion())
    running = coroutine.create(function()
        -- Global functions and variables of a suite are not visible in the other ones
        local environment = setmetatable({}, { __index = api })
        for _, chunk in ipairs({ { readFile(suites .. SEP .. "common.lua") or "", "common.lua" }, { content, name } }) do
            local func, message = load(chunk[1], chunk[2], "t", environment)
            if not func then error(message, 0) end
            func()
        end
    end)
end


local function startNextSuite()
    local name = getSuites(exchange)[1]
    if name then
        local file = exchange .. SEP .. name
        local content = readFile(file)
        os.remove(file .. ".done")
        if content and os.rename(file, file .. ".done") then startSuite(name, content) end
        return
    end

    name = table.remove(queue, 1)
    if name then startSuite(name, assert(readFile(suites .. SEP .. name))) end
end


local function runAll()
    if running or #queue > 0 then return end
    queue = getSuites(suites)
    counts = { PASS = 0, FAIL = 0, SKIP = 0 }
    if #queue == 0 then summary = "No tests found in the folder 'suites'." end
end


local function draw()
    gfx.set(0.15, 0.15, 0.15)
    gfx.rect(0, 0, gfx.w, gfx.h)
    gfx.set(0.9, 0.9, 0.9)
    gfx.x, gfx.y = 10, 10
    gfx.drawstr("DrivenByMoss4Reaper test runner\n\n" .. status .. "\n" .. summary .. "\n\nPress R to run all tests.\nClose this window to stop.\nPress D to stop and remove the test controller (after a restart).")
    gfx.update()
end


local function loop()
    local char = gfx.getchar()
    if char < 0 then return end
    if char == string.byte("d") or char == string.byte("D") then
        os.remove(markerFile)
        gfx.quit()
        return
    end
    if char == string.byte("r") or char == string.byte("R") then runAll() end

    if running then
        local ok, message = coroutine.resume(running)
        if not ok then addResult("FAIL", "Suite", message) end
        if not ok or coroutine.status(running) == "dead" then
            table.insert(results.lines, "DONE")
            flushResults()
            running, results = nil, nil
        end
    else
        status = "Waiting for tests..."
        startNextSuite()
    end

    draw()
    reaper.defer(loop)
end


reaper.RecursiveCreateDirectory(exchange, 0)
reaper.RecursiveCreateDirectory(work, 0)
removeOldMessages()
removeOldProjects()
if readFile(markerFile) ~= exchange then
    writeFile(markerFile, exchange)
    reaper.MB("The test controller is now enabled. Please restart Reaper and start this script again.", "DrivenByMoss4Reaper test runner", 0)
else
    gfx.init("DrivenByMoss4Reaper test runner", 520, 170)
    loop()
end
