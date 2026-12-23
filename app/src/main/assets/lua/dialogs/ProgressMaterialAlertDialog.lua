local _M = {}
local bindClass = luajava.bindClass
local MaterialAlertDialogBuilder = bindClass "com.google.android.material.dialog.MaterialAlertDialogBuilder"
local WindowManager = bindClass "android.view.WindowManager"

local dialog
local alertDialog

-- dp2px 并非全局（env.lua 里只有 MyUI.dp2px），旧实现直呼 nil 全局
local function dp2pxLocal(v)
  if MyUI and MyUI.dp2px then return MyUI.dp2px(v) end
  local ok, r = pcall(function()
    return math.floor(v * activity.getResources().getDisplayMetrics().density + 0.5)
  end)
  if ok then return r end
  return v
end

function _M.show()
  -- dialog 是 MaterialAlertDialogBuilder：旧实现先 dialog.show()（Builder.show
  -- 返回 void，dialog 被赋成 nil），随后 dialog.create() / dialog.show() 连环对
  -- nil 取值，一调用即崩；且窗口参数应设置在 create() 出的 AlertDialog 上
  alertDialog = dialog.create()
  alertDialog.show()
  local window = alertDialog.getWindow()
  local layoutParams = WindowManager.LayoutParams()
  layoutParams.copyFrom(window.getAttributes())
  layoutParams.width = dp2pxLocal(200)
  layoutParams.height = dp2pxLocal(315)
  window.setAttributes(layoutParams)
  return _M
end

function _M.dismiss()
  if alertDialog then
    pcall(function() alertDialog.dismiss() end)
  end
  return _M
end

-- 转发 Builder / AlertDialog 的其余方法（setTitle、isShowing 等）。
-- 旧实现的 __index = lambda(self,...):dialog[...] 不是合法 Lua 5.3 语法，
-- 该文件根本无法完成加载，require 它的 OkHttp.lua 整体不可用
setmetatable(_M, {
  __index = function(_, key)
    local target = alertDialog or dialog
    if target == nil then return nil end
    local ok, v = pcall(function() return target[key] end)
    if not ok or v == nil then return nil end
    if type(v) == "function" then
      return function(_, ...) return v(target, ...) end
    end
    return v
  end,
})

return function(...)
  dialog = MaterialAlertDialogBuilder(...)
    .setView(loadlayout("layout.progress"))
  return _M
end
