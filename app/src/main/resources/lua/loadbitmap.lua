local LuaBitmap = luajava.bindClass "com.androlua.LuaBitmap"

local function loadbitmap(path)
    local context = activity or service
    if context == nil then
        error("loadbitmap 需要在 activity/service 环境中调用", 2)
    end
    if not path:find("^https?://") and not path:find("%.%w+$") then
        path = path .. ".png"
    end
    return LuaBitmap.getBitmap(context, path)
end

return loadbitmap
