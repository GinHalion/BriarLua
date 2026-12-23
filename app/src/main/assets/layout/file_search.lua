local bindClass = luajava.bindClass
local LinearLayoutCompat = bindClass "androidx.appcompat.widget.LinearLayoutCompat"
local AppCompatEditText = bindClass "androidx.appcompat.widget.AppCompatEditText"
local AppCompatImageView = bindClass "androidx.appcompat.widget.AppCompatImageView"
local MaterialDivider = bindClass "com.google.android.material.divider.MaterialDivider"

return {
  LinearLayoutCompat,
  id = "myFileSearchBar",
  layout_width = -1,
  layout_height = "wrap_content",
  orientation = "vertical",
  backgroundColor = MyColor.colorBackground,

  {
    LinearLayoutCompat,
    layout_width = -1,
    layout_height = "wrap_content",
    orientation = "horizontal",
    gravity = "center_vertical",
    paddingLeft = "8dp",
    paddingRight = "4dp",
    paddingTop = "4dp",
    paddingBottom = "4dp",

    {
      AppCompatImageView,
      id = "myFileSearchIcon",
      layout_width = "40dp",
      layout_height = "40dp",
      scaleType = "centerInside",
      padding = "9dp",
    },

    {
      AppCompatEditText,
      id = "myFileSearchInput",
      layout_width = 0,
      layout_weight = 1,
      layout_height = "wrap_content",
      layout_marginLeft = "6dp",
      singleLine = true,
      imeOptions = "actionSearch",
      textSize = "14sp",
      textColor = MyColor.colorOnBackground,
      hint = "搜索文件树",
      background = "#00000000",
      minHeight = "40dp",
      paddingBottom = "8dp",
      paddingTop = "8dp",
      paddingLeft = "4dp",
    },

    {
      AppCompatImageView,
      id = "myFileSearchPrev",
      layout_width = "40dp",
      layout_height = "40dp",
      scaleType = "centerInside",
      padding = "9dp",
    },

    {
      AppCompatImageView,
      id = "myFileSearchNext",
      layout_width = "40dp",
      layout_height = "40dp",
      scaleType = "centerInside",
      padding = "9dp",
    },

    {
      AppCompatImageView,
      id = "myFileSearchClear",
      layout_width = "40dp",
      layout_height = "40dp",
      scaleType = "centerInside",
      padding = "9dp",
    },
  },

  {
    MaterialDivider,
    layout_width = -1,
  },
}
