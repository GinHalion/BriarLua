local json = {}
local unpack  = unpack or table.unpack
local tconcat = table.concat

local function utf8_char(cp)
    if utf8 and utf8.char then
        local ok, s = pcall(utf8.char, cp)
        if ok then return s end
    end
    -- 手工兜底编码
    if cp < 0x80 then
        return string.char(cp)
    elseif cp < 0x800 then
        return string.char(0xC0 + cp // 64, 0x80 + cp % 64)
    elseif cp < 0x10000 then
        return string.char(0xE0 + cp // 4096, 0x80 + (cp // 64) % 64, 0x80 + cp % 64)
    end
    return string.char(0xF0 + cp // 262144, 0x80 + (cp // 4096) % 64,
                       0x80 + (cp // 64) % 64, 0x80 + cp % 64)
end

local encode_types

local escape_map = {
    ['"']  = '\\"',
    ['\\'] = '\\\\',
    ['\b'] = '\\b',
    ['\f'] = '\\f',
    ['\n'] = '\\n',
    ['\r'] = '\\r',
    ['\t'] = '\\t',
}

local function escape_string(s)
    return s:gsub('[%c\\"]', escape_map)
end

local function is_array(t)
    local max = 0
    for k in pairs(t) do
        if type(k) ~= "number" or k % 1 ~= 0 or k < 1 then
            return false
        end
        if k > max then max = k end
    end
    return max
end

local encode_number = function(value)
    return tostring(value)
end

local encode_string = function(value)
    return '"' .. escape_string(value) .. '"'
end

local encode_boolean = function(value)
    return value and "true" or "false"
end

local encode_table = function(value)
    local len = is_array(value)
    local et = encode_types
    if len then
        local parts = {}
        for i = 1, len do
            local v = value[i]
            parts[i] = et[type(v)](v)
        end
        return tconcat({ "[", tconcat(parts, ","), "]" })
    end
    
    local parts = {}
    local i = 1
    for k, v in pairs(value) do
        if type(k) == "string" then
            parts[i] = tconcat({ '"', escape_string(k), '":', et[type(v)](v) })
            i = i + 1
        end
    end
    return tconcat({ "{",tconcat(parts, ","), "}" })
end

local encode_nil = function()
    return "null"
end

encode_types = {
        number  = encode_number,
        string  = encode_string,
        boolean = encode_boolean,
        table   = encode_table,
        ["nil"] = encode_nil,
        
        ["function"] = function() error("Unsupported type: function") end,
        ["userdata"] = function() error("Unsupported type: function") end,
        ["thread"] = function() error("Unsupported type: function") end
}

json.encode = function(value)
    local t = type(value)
    return encode_types[t](value)
end

local prettify_types

local prettify_table = function(value, tab, level, isarray)
    local pt = prettify_types
    local T = isarray and "\n" .. tab:rep(level) or ""
    
    local len = is_array(value)
    if len then
        local t
        local parts = {}
        for i = 1, len do
            local v = value[i]
            t = type(v)
            parts[i] = pt[t](v, tab, level+1, true)
        end
        local T2 = ""
        if t == "table" then
            T2 = "\n" .. tab:rep(level)
        end
        return tconcat({T, "[", tconcat(parts, ", "), T2, "]" })
    end
    
    local parts = {}
    local i = 1
    for k, v in pairs(value) do
        if type(k) == "string" then
            parts[i] = tconcat({tab, '"', escape_string(k), '": ', pt[type(v)](v, tab, level+1) })
            i = i + 1
        end
    end
    return tconcat({ "{\n", tab:rep(level), tconcat(parts, ",\n" .. tab:rep(level)), "\n", tab:rep(level), "}" })
end

prettify_types = {
        table   = prettify_table,
        
        number  = encode_number,
        string  = encode_string,
        boolean = encode_boolean,
        ["nil"] = encode_nil,
        
        ["function"] = function() error("Unsupported type: function") end,
        ["userdata"] = function() error("Unsupported type: function") end,
        ["thread"] = function() error("Unsupported type: function") end
}

json.prettify = function(value, tab)
    tab = tab or "  "
    local t = type(value)
    return prettify_types[t](value, tab, 0)
end

local decode_types

local back_escape_map = {
    ['\\"']  = '"',
    ['\\\\'] = '\\',
    ['\\b']  = '\b',
    ['\\f']  = '\f',
    ['\\n']  = '\n',
    ['\\r']  = '\r',
    ['\\t']  = '\t',
}

local function back_escape_string(s)
    -- \uXXXX（含代理对）按 JSON 规范解码为 UTF-8；此前中文转义原样透出为乱码
    s = s:gsub("\\u([dD][89aAbB]%x%x)\\u([dD][cdefCDEF]%x%x)", function(h, l)
        local hi = tonumber(h, 16)
        local lo = tonumber(l, 16)
        if hi and lo then
            return utf8_char(0x10000 + (hi - 0xD800) * 0x400 + (lo - 0xDC00))
        end
    end)
    s = s:gsub("\\u(%x%x%x%x)", function(h)
        local cp = tonumber(h, 16)
        if cp then
            -- 孤立代理码位替换为 U+FFFD，避免产出非法 UTF-8
            if cp >= 0xD800 and cp <= 0xDFFF then return utf8_char(0xFFFD) end
            return utf8_char(cp)
        end
    end)
    return s:gsub('[\\][bfnrt"\\]', back_escape_map)
end

local decode_number = function(value, pos)
    local _, p = value:find("[-]?%d+%.?%d*[eE]?[+-]?%d*", pos)
    if not p then return nil, pos end
    return tonumber(value:sub(pos, p)), p+1
end

local decode_string = function(value, pos)
    local p = pos
    local lp1, lp2
    
    while true do
        lp1, lp2 = value:find('\\*"', p+1)
        if not lp1 then return nil, pos end
        p = lp2
        if (lp1-lp2)%2 == 0 then break end
    end
    
    local v = value:sub(pos+1, p-1)
    return back_escape_string(v), p+1
end

local decode_boolean = function(value, pos)
    local v = value:sub(pos, pos)
    if v == "t" then
        return true, pos+4
    end
    return false, pos+5
end

local decode_nil = function(value, pos)
    return nil, pos+4
end

local decode_object = function(value, pos, lenv)
    local t = {}
    local iskey = false
    local key = ""
    
    local i = pos+1
    while i <= lenv do
        -- 截断输入时 find 会返回 nil，旧代码对 nil 取下标直接报错；
        -- 子解码失败（无进展）也必须终止，否则同一位置循环死循环（ANR）
        local p = value:find("[-0-9tfn%[%{%}\"]", i)
        if not p then return nil, pos end
        local v = value:sub(p, p)
        
        if v == "}" then return t, p+1 end
        
        iskey = not iskey
        
        if iskey then
            local newi
            key, newi = decode_string(value, p)
            if key == nil or newi == nil or newi <= p then return nil, pos end
            i = newi
        else
            local val, newi
            val, newi = decode_types[v](value, p, lenv)
            if newi == nil or newi <= p then return nil, pos end
            t[key] = val
            i = newi
        end
    end
    return nil, pos
end

local decode_array = function(value, pos, lenv)
    local t = {}
    local tlen = 0
    
    local i = pos+1
    while i <= lenv do
        local p = value:find("[-0-9tfn%[%{%]\"]", i)
        if not p then return nil, pos end
        local v = value:sub(p, p)
        
        if v == "]" then return t, p+1 end
        
        local val, newi
        val, newi = decode_types[v](value, p, lenv)
        if newi == nil or newi <= p then return nil, pos end
        tlen = tlen+1
        t[tlen] = val
        i = newi
    end
    return nil, pos
end

decode_types = {
        ['{'] = decode_object,
        ['['] = decode_array,
        ['t'] = decode_boolean,
        ['f'] = decode_boolean,
        ['n'] = decode_nil,
        ['"'] = decode_string,
        ['-'] = decode_number,
        ['0'] = decode_number,
        ['1'] = decode_number,
        ['2'] = decode_number,
        ['3'] = decode_number,
        ['4'] = decode_number,
        ['5'] = decode_number,
        ['6'] = decode_number,
        ['7'] = decode_number,
        ['8'] = decode_number,
        ['9'] = decode_number
}

json.decode = function(value)
    local t = {}
    local tlen = 0
    
    local lenv = #value
    
    local i = 1
    while i <= lenv do
        local p = value:find("[-0-9tfn%[%{\"]", i)
        if not p then break end
        
        local v = value:sub(p, p)
        
        local val, newi
        val, newi = decode_types[v](value, p, lenv)
        -- 截断/残缺输入：子解码无进展时必须终止，返回 nil（旧实现同位死循环 ANR）
        if newi == nil or newi <= p then
            return nil
        end
        tlen = tlen+1
        t[tlen] = val
        i = newi
    end
    
    return unpack(t)
end

return json