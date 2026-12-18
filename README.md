# 量知 MeasureMind

用手机做数学估测实验。学生先猜长度、面积或角度，再测量并比较偏差。

## 课堂演示

1. 打开「选择任务」，填写昵称和估测值。也可以从「自由测量」进入。
2. 在光线充足、有纹理的平面上缓慢移动手机，识别平面后依次取点。角度的第二点是顶点，面积沿边界顺序取点。
3. 如果设备缺少 Google Play Services for AR，可从系统文件选择器导入正对物体拍摄的照片。让尺子和物体在同一平面，先标两个已知距离的点并输入厘米数，再测物体。角度无需标尺。
4. 保存后打开「测量记录」查看或分享结果。「教师管理」可添加任务和查看统计。数据只在本机，演示时可让同学轮流使用一台手机。估测偏差以应用测量值为基准，仪器精度需另外用直尺核对。

## 构建

Android Studio 打开项目，使用 JDK 17、Android SDK 35。Windows 下运行：

    .\gradlew.bat testDebugUnitTest assembleDebug

输出为 app/build/outputs/apk/debug/app-debug.apk。最低 Android 8。不同签名的安装包无法互相覆盖，卸载会清除本机记录。

## 分工与复用

- ArActivity 使用 Google ARCore 1.58.0（支持 Android 17 / 16KB 内存页对齐，不可用时可一键改用照片测量），PhotoActivity 使用 Android 系统图片选择器。两种模式共用 Geometry 和 MeasureActivity。参阅 [ARCore 条款](https://developers.google.com/ar/develop/terms)。
- BaseScreen 复用页面布局和控件。TasksActivity、HistoryActivity 和 TeacherActivity 共用 Classroom 的 SQLite 数据。
- [Pixel Measure 固定版本](https://github.com/Yaakovyitzchak1231/pixel-measure-oss/tree/fe91f833ef7193b4ceac53f5ebdad2111012a250) 提供 Geometry、BackgroundRenderer、几何测试、bg_pill 和四个按钮图标。调整了包名、测量接口和角度逻辑。保留 [MIT 许可](LICENSE-PixelMeasure.txt) 及包内声明。
