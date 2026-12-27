# SvoShop для NeoForge 1.21.1

Модуль `shop` входит в [общую сборку SvoCraft](https://github.com/thefakedevs/svo-game/tree/master/neoforge-1.21.1). Содержимое этой папки соответствует [исходникам модуля](https://github.com/thefakedevs/svo-game/tree/master/neoforge-1.21.1/shop) на момент выпуска.

Для отдельной правки скопируйте `src` и `LICENSE` в каталог `shop` общей сборки. Из её корня выполните команды на JDK 21 с установленными зависимостями.

```powershell
gradle prepareDeps
.\build.ps1 -Module all -WithTests
```
