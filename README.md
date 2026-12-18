# 量知 MeasureMind

用手机做数学估测实验。学生先猜长度、面积或角度，再测量并比较偏差。

## 课堂演示

1. 首页点「连续测距」，沿桌子相邻两边依次取三个点。移动时看当前线段读数，确认后看累计长度。撤销一次，检查是否只剩第一段。
2. 用「空间角度」依次选纸箱的上沿、公共顶点、竖边，观察是否接近 90°。三点要落在能被识别的实物上。面积沿同一平面边界顺序取点。
3. 实时三维测量需要 Google Play Services for AR。缺少服务时，在手机自带应用商店搜索 ARCore，安装或更新 Google LLC 提供的服务后返回重新检测。若搜不到，请核对[中国大陆机型名单](https://developers.google.cn/ar/devices?hl=zh-cn)。也可从文件选择器导入照片。让尺子和物体在同一平面，先标两个已知距离的点并输入厘米数，再测物体。角度无需标尺。
4. 保存后打开「测量记录」查看或分享结果。「估测挑战」可先猜后量。「课堂管理」可添加任务和查看统计。数据只在本机，演示时可让同学轮流使用一台手机。估测偏差以应用测量值为基准，仪器精度需另外用直尺核对。

## 构建

Android Studio 打开项目，使用 JDK 17、Android SDK 36 和 Build Tools 35.0.0。Windows 下运行：

    .\gradlew.bat testDebugUnitTest assembleDebug

输出为 app/build/outputs/apk/debug/app-debug.apk。最低 Android 8。不同签名的安装包无法互相覆盖，卸载会清除本机记录。

## 分工与复用

- ArActivity 使用 Google ARCore 1.58.0，PhotoActivity 使用 Android 系统图片选择器。两种模式共用 Geometry 和 MeasureActivity。参阅 [ARCore 条款](https://developers.google.com/ar/develop/terms)。
- BaseScreen 复用页面布局和控件。TasksActivity、HistoryActivity 和 TeacherActivity 共用 Classroom 的 SQLite 数据。
- [Pixel Measure 固定版本](https://github.com/Yaakovyitzchak1231/pixel-measure-oss/tree/fe91f833ef7193b4ceac53f5ebdad2111012a250) 提供 Geometry、BackgroundRenderer、几何测试、bg_pill 和四个按钮图标。调整了包名、测量接口和角度逻辑。保留 [MIT 许可](LICENSE-PixelMeasure.txt) 及包内声明。
