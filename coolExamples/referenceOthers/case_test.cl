class B inherits A {};
class A {};
class C inherits A {};
class D inherits B {};

class Main {
	c: A <- case self of
		n : A => (new A);
		n : B => (new B);
		n : C => (new C);
		n : D => (new D);
	esac;

	main(): Int {
		0
	};
};
