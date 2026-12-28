package com.classicfoo.photoenhancer;
public class PhotoMathTest {
 public static void main(String[] args){
  int[] p=new int[300];java.util.Arrays.fill(p,0xff303030);
  PhotoMath.Plan plan=PhotoMath.auto(p);
  if(!plan.apply||plan.gamma>=1)throw new AssertionError("Dark image not lifted");
  int a=PhotoMath.tone(p[0],PhotoMath.lut(plan,48),plan.saturation);
  if((a&255)<=48)throw new AssertionError("No brightening");
  if(PhotoMath.tone(0x807f7f7f,PhotoMath.lut(new PhotoMath.Plan(false,1,1,1,1,1,""),128),1)!=0x807f7f7f)throw new AssertionError("Identity");
  try{new PhotoMath.Plan(true,Double.NaN,1,1,1,1,"");throw new AssertionError("accepted NaN");}catch(IllegalArgumentException expected){}
  if(PhotoMath.sharpen(0xff808080,0xff808080,0xff808080,0xff808080,0xff808080,1.8)!=0xff808080)throw new AssertionError("flat sharpening");
  System.out.println("Photo tone, clipping, identity and bounds verified");
 }
}
