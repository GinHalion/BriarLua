local bindClass = luajava.bindClass
local Context = bindClass "android.content.Context"
local ColorStateList = bindClass "android.content.res.ColorStateList"

local _M = {}
local bound = false
local pendingRunnable = nil

local function resolveAttrRes(attrField)
  local ok, resId = pcall(function()
    local ta = activity.getTheme().obtainStyledAttributes({attrField})
    local id = ta.getResourceId(0, 0)
    ta.recycle()
    return id
  end)
  return ok and resId or 0
end

local function hideIme()
  pcall(function()
    local imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE)
    if imm then imm.hideSoftInputFromWindow(myFileSearchInput.getWindowToken(), 0) end
  end)
end

local function applySearch(kw)
  if activity.isDestroyed() or activity.isFinishing() then return end
  pcall(function() myFileTree.search(kw) end)
end

function _M.init()
  if bound or not myFileSearchInput then return end
  bound = true

  pcall(function()
    local tint = ColorStateList.valueOf(MyColor.colorOnSurfaceVariant)
    myFileSearchIcon.setImageResource(R.drawable.ic_search)
    myFileSearchIcon.setImageTintList(tint)
    myFileSearchClear.setImageResource(R.drawable.ic_close)
    myFileSearchClear.setImageTintList(tint)
    myFileSearchPrev.setImageResource(R.drawable.ic_chevron_up)
    myFileSearchPrev.setImageTintList(tint)
    myFileSearchNext.setImageResource(R.drawable.ic_chevron_down)
    myFileSearchNext.setImageTintList(tint)
    myFileSearchInput.setHintTextColor(MyColor.colorOnSurfaceVariant)

    local borderless = resolveAttrRes(
      (bindClass "android.R$attr").selectableItemBackgroundBorderless)
    if borderless ~= 0 then
      myFileSearchIcon.setBackgroundResource(borderless)
      myFileSearchClear.setBackgroundResource(borderless)
      myFileSearchPrev.setBackgroundResource(borderless)
      myFileSearchNext.setBackgroundResource(borderless)
    end
  end)

  myFileSearchInput.addTextChangedListener({
    beforeTextChanged = function(s, a, b, c) end,
    onTextChanged = function(s, a, b, c) end,
    afterTextChanged = function(s)
      local kw = tostring(s or "")
      if pendingRunnable then
        pcall(function() myFileSearchInput.removeCallbacks(pendingRunnable) end)
      end
      pendingRunnable = luajava.createProxy("java.lang.Runnable", {
        run = function()
          pendingRunnable = nil
          if activity.isDestroyed() or activity.isFinishing() then return end
          if kw == "" then
            pcall(function() myFileTree.clearSearch() end)
           else
            applySearch(kw)
          end
        end,
      })
      pcall(function() myFileSearchInput.postDelayed(pendingRunnable, 120) end)
    end,
  })

  myFileSearchInput.setOnEditorActionListener(luajava.createProxy(
    "android.widget.TextView$OnEditorActionListener", {
      onEditorAction = function(v, actionId, event)
        hideIme()
        return true
      end,
    }))

  myFileSearchPrev.onClick = function()
    pcall(function() myFileTree.jumpMatch(-1) end)
    hideIme()
  end

  myFileSearchNext.onClick = function()
    pcall(function() myFileTree.jumpMatch(1) end)
    hideIme()
  end

  myFileSearchClear.onClick = function()
    pcall(function() myFileSearchInput.setText("") end)
    hideIme()
  end
end

function _M.clear()
  pcall(function() myFileSearchInput.setText("") end)
  pcall(function() myFileTree.clearSearch() end)
end

return _M
