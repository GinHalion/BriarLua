local _M = {}
local bindClass = luajava.bindClass
local PackageManager = bindClass "android.content.pm.PackageManager"

local function cloneTable(t)
    local copy = {}
    for k, v in pairs(t) do copy[k] = v end
    return copy
end

function _M:with()
    local new = cloneTable(self)
    new.permissions = {}
    return new
end

function _M:permissionGroup(...)
    for _, p in ipairs({...}) do
        self:permission(p)
    end
    return self
end

function _M:permission(...)
    local args = {...}
    if #args == 1 and type(args[1]) == "table" then args = args[1] end
    for _, p in ipairs(args) do
        if not table.contains(self.permissions, p) then
            table.insert(self.permissions, p)
        end
    end
    return self
end

function _M:getDeniedPermissions(list)
    local perms = list or self.permissions
    local denied = {}
    for _, p in ipairs(perms) do
        if activity.checkCallingOrSelfPermission(p) ~= 0 then
            table.insert(denied, p)
        end
    end
    return denied
end

function _M:allPermission()
    local denied = self:getDeniedPermissions()
    return self:permission(denied)
end

function _M:callback(fn)
    self.callbackt = fn
    return self
end

function _M:start()
    self.permissions = self:getDeniedPermissions(self.permissions)
    if #self.permissions == 0 then
        task(20, function() pcall(self.callbackt, true, {}, {}) end)
        return self
    end

    -- 请求码使用常量，回调必须核对：同一页面若有其他权限请求
    -- （如 Info 页 ICON_REQUEST_CODE），结果会一并广播到本函数，
    -- 不校验会导致他方结果被误当本次权限结果回调。
    -- 同时保留并转发页面已有的同名全局回调，避免相互覆盖丢事件。
    local REQUEST_CODE = 10000
    activity.requestPermissions(self.permissions, REQUEST_CODE)

    local prevHandler = rawget(_G, "onRequestPermissionsResult")
    function onRequestPermissionsResult(requestCode, permissions, grantResults)
        if tonumber(requestCode) == REQUEST_CODE then
            local granted, denied = {}, {}
            for i = 0, #permissions - 1 do
                if grantResults[i] == PackageManager.PERMISSION_GRANTED then
                    table.insert(granted, permissions[i])
                else
                    table.insert(denied, permissions[i])
                end
            end
            pcall(self.callbackt, #denied == 0, granted, denied)
        end
        if type(prevHandler) == "function" then
            pcall(prevHandler, requestCode, permissions, grantResults)
        end
    end

    return self
end

function _M.checkPermission(...)
    local args = {...}
    if #args == 1 then
        if type(args[1]) == "table" then
            return _M.checkPermission(table.unpack(args[1]))
        else
            return activity.checkCallingOrSelfPermission(args[1]) == 0
        end
    end

    local denied = {}
    for _, p in ipairs(args) do
        if activity.checkCallingOrSelfPermission(p) ~= 0 then
            table.insert(denied, p)
        end
    end
    return denied
end

function table.contains(tbl, val)
    for _, v in ipairs(tbl) do
        if v == val then return true end
    end
    return false
end

return _M