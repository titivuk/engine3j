package com.github.titivuk.engine3j;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JSlider;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Based on the tutorial
 * http://blog.rogach.org/2015/08/how-to-create-your-own-simple-3d-render.html
 */
public class DemoViewer {
  static void main() {
    JFrame frame = new JFrame();
    Container pane = frame.getContentPane();
    pane.setLayout(new BorderLayout());

    // slider to control horizontal rotation
    JSlider headingSlider = new JSlider(0, 360, 180);
    pane.add(headingSlider, BorderLayout.SOUTH);

    JSlider pitchSlider = new JSlider(-90, 90, 0);
    pane.add(pitchSlider, BorderLayout.EAST);

    JPanel renderPanel = new JPanel() {
      @Override
      public void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, getWidth(), getHeight());

        double heading = Math.toRadians(headingSlider.getValue());
        Matrix3 xzRotation = new Matrix3(new double[]{
            Math.cos(heading), 0, -Math.sin(heading),
            0, 1, 0,
            Math.sin(heading), 0, Math.cos(heading)
        });
        double pitch = Math.toRadians(pitchSlider.getValue());
        Matrix3 yzRotation = new Matrix3(new double[]{
            1, 0, 0,
            0, Math.cos(pitch), Math.sin(pitch),
            0, -Math.sin(pitch), Math.cos(pitch)
        });
        Matrix3 transform = xzRotation.multiply(yzRotation);

        BufferedImage img = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_ARGB);

        // depth buffer which stores depth of the pixels
        double[] zBuffer = new double[img.getWidth() * img.getHeight()];
        Arrays.fill(zBuffer, Double.NEGATIVE_INFINITY);

        List<Triangle> tris = createTris();

        // sphere
        for (int i = 0; i < 4; i++) {
          tris = inflate(tris);
        }

        for (Triangle t : tris) {
          Vertex v1 = transform.transform(t.v1());
          Vertex v2 = transform.transform(t.v2());
          Vertex v3 = transform.transform(t.v3());

          // center triangle
          v1 = new Vertex(v1.x() + getWidth() / 2, v1.y() + getHeight() / 2, v1.z());
          v2 = new Vertex(v2.x() + getWidth() / 2, v2.y() + getHeight() / 2, v2.z());
          v3 = new Vertex(v3.x() + getWidth() / 2, v3.y() + getHeight() / 2, v3.z());

          // calculate surface normal vertex using cross product
          Vertex ab = new Vertex(v2.x() - v1.x(), v2.y() - v1.y(), v2.z() - v1.z());
          Vertex ac = new Vertex(v3.x() - v1.x(), v3.y() - v1.y(), v3.z() - v1.z());
          // 3d determinant
          // |   i       j       k    |
          // | ab.x(), ab.y(), ab.z() |
          // | ac.x(), ac.y(), ac.z() |
          double normalX = ab.y() * ac.z() - ab.z() * ac.y();
          double normalY = ab.z() * ac.x() - ab.x() * ac.z();
          double normalZ = ab.x() * ac.y() - ab.y() * ac.x();
          double normalLen = Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ);
          Vertex normal = new Vertex(
              normalX / normalLen,
              normalY / normalLen,
              normalZ / normalLen
          );

          // light source is behind the camera (it comes from our eyes), so light vector would be [0, 0, 1]
          // use Dot product (Скалярное произведение) to calculate cosine between light and normal vector
          // ab = |a||b|cos(x) = a.x * b.x + a.y * b.y + a.z * b.z
          // cos(x) =  (a.x * b.x + a.y * b.y + a.z * b.z) / (|a||b|)
          // but light vertex len = 1 and normal len also = 1 since we normalized it
          // moreover, light.x and light.y = 0
          // so, instead of (normal.x() * light.x() + normal.y() * light.y() + normal.z() * light.z()) / (normalLen * lightLen)
          double lightAngleCos = Math.abs(normal.z());

          // calc rectangular bounds for triangle
          int minX = (int) Math.max(0, Math.ceil(Math.min(v1.x(), Math.min(v2.x(), v3.x()))));
          int maxX = (int) Math.min(getWidth() - 1, Math.floor(Math.max(v1.x(), Math.max(v2.x(), v3.x()))));
          int minY = (int) Math.max(0, Math.ceil(Math.min(v1.y(), Math.min(v2.y(), v3.y()))));
          int maxY = (int) Math.min(getHeight() - 1, Math.floor(Math.max(v1.y(), Math.max(v2.y(), v3.y()))));

          // calculate double triangle area
          // use cross product (векторное произведение)
          // result vector len is equal to area of parallelogram
          // we have 3 points: v1, v2 and v3
          // pick one point v3 and calculate two vectors A and B:
          // A = v3->v2 = (v2.x - v3.x, v2.y - v3.y)
          // B = v3->v1 = (v1.x - v3.x, v1.y - v3.y)
          // cross product can be calculated as determinant
          // | v2.x-v3.x  v2.y-v3.y | => (v2.x - v3.x)(v1.y-v3.y) - (v2.y-v3.y)(v1.x-v3.x)
          // | v1.x-v3.x  v1.y-v3.y |
          double doubleTriangleArea = (v2.x() - v3.x()) * (v1.y() - v3.y()) - (v2.y() - v3.y()) * (v1.x() - v3.x());

          // calculate barycentric coordinates with respect to triangle
          // for every pixel that can be inside triangle
          for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
              // calculate double area for 3 triangles (P, v2, v3), (v1, P, v3) and (v1 ,v2, P) where P = (x,y)
              // we should keep points direction the same as for (v1, v2, v3) triangle calculated before
              // otherwise areas will have different signs (pos/negative)
              // for every coordinate, replace corresponding v[i] with (x, y)
              double b1 = ((v2.x() - v3.x()) * (y - v3.y()) - (v2.y() - v3.y()) * (x - v3.x())) / doubleTriangleArea;
              double b2 = ((x - v3.x()) * (v1.y() - v3.y()) - (y - v3.y()) * (v1.x() - v3.x())) / doubleTriangleArea;
              double b3 = ((v2.x() - x) * (v1.y() - y) - (v2.y() - y) * (v1.x() - x)) / doubleTriangleArea;

              // point is inside triangle if 0 < b[i] < 1
              // point is on the edge of triangle if 0 <= b[i] <= 1 and some b[i] = 0
              if (0 <= b1 && b1 <= 1 && 0 <= b2 && b2 <= 1 && 0 <= b3 && b3 <= 1) {
                // barycentric coordinates show how close P to v[i]
                // if b1 = 1, then P = v1
                // if x = v1.x() and y = v1.y()
                // then b1 and doubleTriangleArea formulas are the same
                // not sure if I understand that formula
                double depth = b1 * v1.z() + b2 * v2.z() + b3 * v3.z();
                int zIndex = y * img.getWidth() + x;
                if (zBuffer[zIndex] < depth) {
                  img.setRGB(x, y, shadeColor(t.color(), lightAngleCos).getRGB());
                  zBuffer[zIndex] = depth;
                }
              }
            }
          }
        }

        g2.drawImage(img, 0, 0, null);
      }
    };

    headingSlider.addChangeListener(e -> renderPanel.repaint());
    pitchSlider.addChangeListener(e -> renderPanel.repaint());

    pane.add(renderPanel, BorderLayout.CENTER);

    frame.setSize(400, 400);
    frame.setVisible(true);
  }

  private static Color shadeColor(Color color, double shade) {
    // While it will give us some shading effect, it will have much quicker falloff than we need.
    // That happens because Java uses sRGB color space, which is already scaled to match our logarithmic color perception.
    // So we need to convert each color from scaled to linear format, apply shade, and then convert back to scaled format
    double readLinear = Math.pow(color.getRed(), 2.4) * shade;
    double greenLinear = Math.pow(color.getGreen(), 2.4) * shade;
    double blueLinear = Math.pow(color.getBlue(), 2.4) * shade;

    return new Color(
        (int) Math.pow(readLinear, 1 / 2.4),
        (int) Math.pow(greenLinear, 1 / 2.4),
        (int) Math.pow(blueLinear, 1 / 2.4)
    );
  }

  private static List<Triangle> createTris() {
    List<Triangle> tris = new ArrayList<>();
    tris.add(new Triangle(
        new Vertex(100, 100, 100),
        new Vertex(-100, -100, 100),
        new Vertex(-100, 100, -100),
        Color.WHITE)
    );
    tris.add(new Triangle(
        new Vertex(100, 100, 100),
        new Vertex(-100, -100, 100),
        new Vertex(100, -100, -100),
        Color.RED)
    );
    tris.add(new Triangle(
        new Vertex(-100, 100, -100),
        new Vertex(100, -100, -100),
        new Vertex(100, 100, 100),
        Color.GREEN)
    );
    tris.add(new Triangle(
        new Vertex(-100, 100, -100),
        new Vertex(100, -100, -100),
        new Vertex(-100, -100, 100),
        Color.BLUE)
    );

    return tris;
  }

  public static List<Triangle> inflate(List<Triangle> tris) {
    // copy pasted that wodo form the source and it works
    List<Triangle> result = new ArrayList<>();
    for (Triangle t : tris) {
      Vertex m1 = new Vertex((t.v1().x() + t.v2().x()) / 2, (t.v1().y() + t.v2().y()) / 2, (t.v1().z() + t.v2().z()) / 2);
      Vertex m2 = new Vertex((t.v2().x() + t.v3().x()) / 2, (t.v2().y() + t.v3().y()) / 2, (t.v2().z() + t.v3().z()) / 2);
      Vertex m3 = new Vertex((t.v1().x() + t.v3().x()) / 2, (t.v1().y() + t.v3().y()) / 2, (t.v1().z() + t.v3().z()) / 2);
      result.add(new Triangle(t.v1(), m1, m3, t.color()));
      result.add(new Triangle(t.v2(), m1, m2, t.color()));
      result.add(new Triangle(t.v3(), m2, m3, t.color()));
      result.add(new Triangle(m1, m2, m3, t.color()));
    }
    List<Triangle> normalized = new ArrayList<>();
    for (Triangle t : result) {
      Vertex[] verts = {t.v1(), t.v2(), t.v3()};
      Vertex[] newVerts = new Vertex[3];
      for (int i = 0; i < 3; i++) {
        Vertex v = verts[i];
        double l = Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z()) / Math.sqrt(30000);
        newVerts[i] = new Vertex(v.x() / l, v.y() / l, v.z() / l);
      }
      normalized.add(new Triangle(newVerts[0], newVerts[1], newVerts[2], t.color()));
    }
    return normalized;
  }
}

record Vertex(double x, double y, double z) {
}

record Triangle(Vertex v1, Vertex v2, Vertex v3, Color color) {
}

class Matrix3 {
  private final double[] values;

  Matrix3(double[] values) {
    this.values = values;
  }

  Matrix3 multiply(Matrix3 other) {
    double[] result = new double[9];

    for (int row = 0; row < 3; row++) {
      for (int col = 0; col < 3; col++) {
        for (int i = 0; i < 3; i++) {
          result[row * 3 + col] += values[row * 3 + i] * other.values[i * 3 + col];
        }
      }
    }

    return new Matrix3(result);
  }

  Vertex transform(Vertex in) {
    return new Vertex(
        in.x() * values[0] + in.y() * values[3] + in.z() * values[6],
        in.x() * values[1] + in.y() * values[4] + in.z() * values[7],
        in.x() * values[2] + in.y() * values[5] + in.z() * values[8]
    );
  }
}

