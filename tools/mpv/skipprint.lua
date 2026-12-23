-- SkipPrint for mpv: marks a show's opening with chapters and skips it once per file.
-- Needs the skipprint tool of this repository (built, see tools/skipprint/README.md), Java and ffmpeg.
-- Set-up and options: tools/mpv/README.md

local msg = require "mp.msg"
local utils = require "mp.utils"

local options = {
    mode = "skip",      -- "skip" jumps over the opening, "mark" only adds the chapters
    show = "",          -- IMDb id of the show (tt1234567); empty: from the file or folder name, then by title
    lookup = true,      -- ask api.tvmaze.com for the id when no name holds one
    jar = "",           -- path of skipprint.jar; empty: ../skipprint/build/skipprint.jar next to this script
    java = "java",
    ffmpeg = "ffmpeg",
    curl = "curl",      -- used for the title lookup only
}
require("mp.options").read_options(options, "skipprint")

local script_dir = utils.split_path(debug.getinfo(1, "S").source:gsub("^@", ""))
local current = 0   -- grows with every file, so an answer for the last file is never used on this one
local skip          -- the range still to be skipped in this file

-- Titles ---------------------------------------------------------------------------------------------

-- "[Group] Some.Show.2019.S01E02.1080p" gives "Some Show", "2019"; nil when the name has no episode number.
local function title_of(name)
    name = name:gsub("^%s*%b[]%s*", ""):gsub("[._]", " ")
    local low = name:lower()
    local cut
    for _, p in ipairs({ "s%d+%s*e%d+", "%f[%d]%d%d?x%d%d%d?%f[%D]", "season%s*%d", "%f[%w]s%d%d?%f[%W]", "%[%d%d%d?%]", "episode%s*%d", "%f[%w]ep?%s*%d+%f[%W]", "%s%-%s*%d%d%d?%d?%f[%D]" }) do
        local at = low:find(p)
        if at and (not cut or at < cut) then cut = at end
    end
    if not cut then return nil end
    local title = name:sub(1, cut - 1)
    local year = title:match("%f[%d]([12][09]%d%d)%f[%D]%W*$")
    if year and title:find("%w.*" .. year) then title = title:gsub("%W*" .. year .. "%W*$", "") else year = nil end
    title = title:gsub("%b()", " "):gsub("%s%-%s", " "):gsub("[%s%-%(%[]+$", ""):gsub("^%s+", "")
    return title, year
end

-- The title in the file name, else in the nearest folder that has one ("Some Show/Season 1/Episode 2.mkv").
local function title_from_path(path)
    local dir, file = utils.split_path(path)
    local title, year = title_of(file)
    if not title then return nil end   -- no episode number: not an episode of a show
    for _ = 1, 2 do
        if title ~= "" then break end
        local folder
        dir, folder = utils.split_path((dir:gsub("[/\\]+$", "")))
        title, year = title_of(folder .. " s1e1")
        title = title or ""
    end
    if title == "" then return nil end
    return title, year
end

local function plain(s) return (s:lower():gsub("[^%w\128-\255]", "")) end

-- Best answer of the lookup: the same name (and year, if the file has one) before the site's own order.
local function pick_show(answer, title, year)
    local best, best_score
    for i, r in ipairs(answer) do
        local show = r.show or {}
        local id = (show.externals or {}).imdb
        if type(id) == "string" and id:match("^tt%d+$") then
            local score = -i
            if plain(show.name or "") == plain(title) then score = score + 100 end
            if year and tostring(show.premiered):sub(1, 4) == year then score = score + 200 end
            if not best or score > best_score then best, best_score = id, score end
        end
    end
    return best
end

-- Running programs -----------------------------------------------------------------------------------

local function run(args, stdin, done)
    local file = current
    mp.command_native_async({ name = "subprocess", args = args, stdin_data = stdin, capture_stdout = true, playback_only = true },
        function(_, result, err)
            if file ~= current then return end
            if not result or result.error_string ~= "" and result.status < 0 then
                msg.error("cannot run " .. args[1] .. ": " .. tostring(err or result.error_string))
            end
            done(result and result.stdout or "", result and result.status or -1)
        end)
end

local function find_show(path, done)
    local dir, file = utils.split_path(path)
    local id = options.show:match("^tt%d+$") or file:match("tt%d%d%d%d%d%d%d+") or dir:match(".*(tt%d%d%d%d%d%d%d+)")
    if id then return done(id) end
    if not options.lookup then return msg.info("no show id in the file or folder name") end
    local title, year = title_from_path(path)
    if not title then return msg.info("this does not look like an episode of a show") end
    run({ options.curl, "-sS", "-m", "15", "-G", "--data-urlencode", "q=" .. title, "https://api.tvmaze.com/search/shows" }, nil,
        function(out)
            local found = pick_show(utils.parse_json(out) or {}, title, year)
            if not found then return msg.info("no show found for the title '" .. title .. "'") end
            msg.info("title '" .. title .. "' is " .. found)
            done(found)
        end)
end

-- Marking and skipping -------------------------------------------------------------------------------

local function mark(song)
    local list = mp.get_property_native("chapter-list") or {}
    for _, new in ipairs({ { title = "Opening", time = song.start }, { title = "Episode", time = song["end"] } }) do
        local taken = false
        for _, c in ipairs(list) do taken = taken or math.abs(c.time - new.time) < 1 end
        if not taken then list[#list + 1] = new end
    end
    table.sort(list, function(a, b) return a.time < b.time end)
    mp.set_property_native("chapter-list", list)
    msg.info(string.format("opening marked: %.2f to %.2f", song.start, song["end"]))
end

local function on_time(_, pos)
    if not skip or not pos or pos < skip.start or pos > skip["end"] - 2 then return end
    msg.info(string.format("opening skipped: %.2f to %.2f", pos, skip["end"]))
    mp.commandv("seek", skip["end"], "absolute+exact")
    skip = nil
end
mp.observe_property("time-pos", "number", on_time)

mp.register_event("file-loaded", function()
    current = current + 1
    skip = nil
    local path = mp.get_property("path", "")
    if path:find("://") then return end   -- local files only: a stream would be downloaded a second time
    path = utils.join_path(mp.get_property("working-directory", ""), path)
    local jar = options.jar ~= "" and mp.command_native({ "expand-path", options.jar }) or utils.join_path(script_dir, "../skipprint/build/skipprint.jar")
    find_show(path, function(show)
        run({ options.java, "-jar", jar, "match", "-", "--show", show, "--json", "--ffmpeg", options.ffmpeg }, path .. "\n",
            function(out, status)
                local r = utils.parse_json(out)
                if not r then return msg.error("skipprint gave no answer (exit code " .. status .. ")") end
                if not r.found then return msg.info("not found: " .. tostring(r.reason)) end
                mark(r.song)
                if options.mode == "skip" then
                    skip = r.skip
                    on_time(nil, mp.get_property_number("time-pos"))
                end
            end)
    end)
end)
mp.register_event("end-file", function() current = current + 1; skip = nil end)
