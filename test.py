import os

def generate_points():
    pts = {(0, 4, 0)}  # 顶点在 y=4

    # 偏移集合（含中心偏移(0,0,0)）
    def offsets(scale):
        return [
            (0, 0, 0),
            (-scale, -scale, -scale),
            (-scale, -scale, scale),
            (scale, -scale, -scale),
            (scale, -scale, scale)
        ]

    # 第1层：将顶点（第0层）复制5份
    layer = {(0, 4, 0)}
    off1 = offsets(1)
    new_layer = set()
    for p in layer:
        for off in off1:
            new_layer.add((p[0] + off[0], p[1] + off[1], p[2] + off[2]))
    pts.update(new_layer)
    layer = new_layer  # 保存第1层点集（5个点）

    # 第2层：复制第1层整体（5个点）5份，偏移 scale=2
    off2 = offsets(2)
    layer2 = set()
    for p in layer:
        for off in off2:
            layer2.add((p[0] + off[0], p[1] + off[1], p[2] + off[2]))
    pts.update(layer2)
    layer = layer2

    # 第3层：复制第2层整体（25个点）5份，偏移 scale=4
    off3 = offsets(4)
    layer3 = set()
    for p in layer:
        for off in off3:
            layer3.add((p[0] + off[0], p[1] + off[1], p[2] + off[2]))
    pts.update(layer3)

    return pts

X_MIN, X_MAX = -9, 9
Y_MIN, Y_MAX = -4, 4
Z_MIN, Z_MAX = -9, 9

def print_layer(points, y):
    print(f"\n当前 y = {y:2d}   (空间 y ∈ [{Y_MIN}, {Y_MAX}])")
    header = "     " + " ".join(f"{z:2d}" for z in range(Z_MIN, Z_MAX+1))
    print(header)
    for x in range(X_MIN, X_MAX+1):
        row = []
        for z in range(Z_MIN, Z_MAX+1):
            row.append('#' if (x, y, z) in points else '.')
        print(f"{x:3d}  " + "".join(row))

def main():
    points = generate_points()
    y = 4  # 默认显示顶点所在层
    while True:
        os.system('cls' if os.name == 'nt' else 'clear')
        print_layer(points, y)
        print("\n按 R (y+1) / F (y-1) / Q (退出)")
        cmd = input("> ").strip().upper()
        if cmd == 'R':
            if y < Y_MAX:
                y += 1
            else:
                input("y 已到最大值，按回车继续...")
        elif cmd == 'F':
            if y > Y_MIN:
                y -= 1
            else:
                input("y 已到最小值，按回车继续...")
        elif cmd == 'Q':
            break
        else:
            input("无效输入，按回车继续...")

if __name__ == "__main__":
    main()